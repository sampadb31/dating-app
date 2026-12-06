package app.wingman.core

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.time.Duration

/** The models Wingman offers. Prices are USD per million tokens, used only for the spend counter. */
enum class ClaudeModel(
    val id: String,
    val label: String,
    val inputPerMillion: Double,
    val outputPerMillion: Double,
    /** Whether the API can retry a declined request on a fallback model (not offered for Haiku). */
    val fallbacks: Boolean,
) {
    OPUS_5_5("claude-opus-5-5", "Claude Opus 5.5 (best replies)", 4.0, 20.0, true),
    SONNET_5_5("claude-sonnet-5-5", "Claude Sonnet 5.5 (faster, half the price)", 2.0, 10.0, true),
    HAIKU_5_5("claude-haiku-5-5", "Claude Haiku 5.5 (cheapest)", 0.10, 0.50, false),
    ;

    companion object {
        val DEFAULT = OPUS_5_5
        fun of(id: String?): ClaudeModel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

data class TokenUsage(val input: Long, val output: Long, val cacheWrite: Long = 0, val cacheRead: Long = 0)

/** Estimated cost in USD. A model Wingman doesn't list (such as a fallback model) is priced like [requested]. */
fun costOf(modelId: String, usage: TokenUsage, requested: ClaudeModel = ClaudeModel.DEFAULT): Double {
    val price = ClaudeModel.entries.firstOrNull { it.id == modelId } ?: requested
    val input = usage.input + usage.cacheWrite * 1.25 + usage.cacheRead * 0.1
    return (input * price.inputPerMillion + usage.output * price.outputPerMillion) / 1_000_000
}

/** An error with a message that can be shown to the user as is. */
class WingmanException(message: String, val kind: Kind, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind { NO_KEY, AUTH, BILLING, RATE, BAD_REQUEST, NETWORK, SERVER, REFUSAL, CUT_OFF, PARSE, OTHER }
}

/** A parsed answer plus which model wrote it and roughly what it cost. */
data class Answer<T>(val data: T, val model: String, val cost: Double)

/**
 * Calls Claude. Each call sends one user turn (screenshot + screen text + the user's profile)
 * and gets back JSON that matches a schema in [Schemas]. Calls block, so run them off the main thread.
 */
class ClaudeService(
    apiKey: String,
    val model: ClaudeModel = ClaudeModel.DEFAULT,
    baseUrl: String? = null,
    maxRetries: Int = 2,
    timeout: Duration = Duration.ofSeconds(120),
) : AutoCloseable {
    private val client: AnthropicClient
    private val mapper = ObjectMapper()

    init {
        if (apiKey.isBlank()) throw WingmanException("Add your Claude API key in Wingman's settings first.", WingmanException.Kind.NO_KEY)
        client = AnthropicOkHttpClient.builder()
            .apiKey(apiKey.trim())
            .maxRetries(maxRetries)
            .timeout(timeout)
            .apply { if (baseUrl != null) baseUrl(baseUrl) }
            .build()
    }

    fun suggest(me: UserProfile, memory: MatchMemory?, screen: CapturedScreen, request: SuggestRequest): Answer<Suggestions> {
        val text = listOf(
            Prompts.describeMe(me),
            Prompts.describeMemory(memory),
            Prompts.describeScreen(screen),
            Prompts.suggestTask(request),
        ).filter { it.isNotBlank() }.joinToString("\n\n")
        val effort = if (request.thinkHarder) BetaOutputConfig.Effort.MEDIUM else BetaOutputConfig.Effort.LOW
        return call(imageBlocks(screen) + textBlock(text), Schemas.SUGGEST, effort, Results::suggestions)
    }

    /** [screens] are the parts of one profile, in the order the user added them. */
    fun analyzeProfile(me: UserProfile, screens: List<CapturedScreen>): Answer<ProfileAnalysis> {
        require(screens.isNotEmpty()) { "No screens to analyze" }
        val content = mutableListOf<BetaContentBlockParam>()
        screens.forEachIndexed { i, screen ->
            content += imageBlocks(screen)
            content += textBlock(Prompts.describeScreen(screen, i + 1, screens.size))
        }
        content += textBlock(Prompts.describeMe(me) + "\n\n" + Prompts.profileTask(screens.size))
        return call(content, Schemas.PROFILE, BetaOutputConfig.Effort.MEDIUM, Results::profile)
    }

    fun learnMe(screen: CapturedScreen, mode: LearnMode): Answer<AboutMe> {
        val text = Prompts.describeScreen(screen) + "\n\n" + Prompts.meTask(mode)
        return call(imageBlocks(screen) + textBlock(text), Schemas.ME, BetaOutputConfig.Effort.MEDIUM, Results::aboutMe)
    }

    /** Rewrites one reply. Pass a [tweak], or null and a [custom] instruction. */
    fun tweak(me: UserProfile, reply: String, tweak: Tweak?, custom: String, conversation: List<ChatLine>): Answer<String> {
        val text = Prompts.describeMe(me) + "\n\n" + Prompts.tweakTask(reply, tweak, custom, conversation)
        return call(listOf(textBlock(text)), Schemas.TWEAK, BetaOutputConfig.Effort.LOW, Results::tweak)
    }

    override fun close() = client.close()

    private fun <T> call(
        content: List<BetaContentBlockParam>,
        schema: Map<String, Any>,
        effort: BetaOutputConfig.Effort,
        parse: (JsonNode) -> T,
    ): Answer<T> {
        val format = BetaJsonOutputFormat.builder()
            .schema(
                BetaJsonOutputFormat.Schema.builder()
                    .apply { schema.forEach { (key, value) -> putAdditionalProperty(key, JsonValue.from(value)) } }
                    .build(),
            )
            .build()
        val params = MessageCreateParams.builder()
            .model(model.id)
            .maxTokens(16_000)
            .system(Prompts.SYSTEM)
            .addUserMessageOfContentBlockParams(content)
            .outputConfig(BetaOutputConfig.builder().effort(effort).format(format).build())
            .apply {
                if (model.fallbacks) {
                    // If the model declines a request, the API retries it on its recommended fallback model.
                    addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                    fallbacksDefault()
                }
            }
            .build()

        val response = try {
            client.beta().messages().create(params)
        } catch (e: Exception) {
            throw friendlyError(e)
        }

        when (response.stopReason().orElse(null)) {
            BetaStopReason.REFUSAL ->
                throw WingmanException("Claude declined to help with this one. Try rewording what you want to say.", WingmanException.Kind.REFUSAL)
            BetaStopReason.MAX_TOKENS ->
                throw WingmanException("The answer got cut off. Try again.", WingmanException.Kind.CUT_OFF)
            else -> Unit
        }

        val text = response.content().mapNotNull { block -> block.text().orElse(null)?.text() }.joinToString("")
        val json = try {
            mapper.readTree(text)
        } catch (e: Exception) {
            null
        }
        if (json == null || !json.isObject) {
            throw WingmanException("Claude's answer wasn't in the expected format. Try again.", WingmanException.Kind.PARSE)
        }

        val usage = response.usage()
        val servedBy = response.model().asString()
        val cost = costOf(
            servedBy,
            TokenUsage(
                input = usage.inputTokens(),
                output = usage.outputTokens(),
                cacheWrite = usage.cacheCreationInputTokens().orElse(0L),
                cacheRead = usage.cacheReadInputTokens().orElse(0L),
            ),
            requested = model,
        )
        return Answer(parse(json), servedBy, cost)
    }

    private fun imageBlocks(screen: CapturedScreen): List<BetaContentBlockParam> {
        val data = screen.screenshotBase64 ?: return emptyList()
        val source = BetaBase64ImageSource.builder()
            .data(data)
            .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
            .build()
        return listOf(BetaContentBlockParam.ofImage(BetaImageBlockParam.builder().source(source).build()))
    }

    private fun textBlock(text: String): BetaContentBlockParam =
        BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(text).build())

    companion object {
        private val BILLING_WORDS = Regex("credit balance|billing|purchase credits", RegexOption.IGNORE_CASE)

        fun friendlyError(e: Throwable): WingmanException = when (e) {
            is WingmanException -> e
            is UnauthorizedException ->
                WingmanException("Your Claude API key was rejected. Paste it again in Wingman's settings.", WingmanException.Kind.AUTH, e)
            is PermissionDeniedException ->
                WingmanException("This API key can't use that model. Pick another model in Wingman's settings.", WingmanException.Kind.AUTH, e)
            is PaymentRequiredException ->
                WingmanException("Your Anthropic account is out of credits. Add credit at platform.claude.com.", WingmanException.Kind.BILLING, e)
            is RateLimitException ->
                WingmanException("Too many requests right now. Wait a minute and try again.", WingmanException.Kind.RATE, e)
            is BadRequestException ->
                if (BILLING_WORDS.containsMatchIn(e.message.orEmpty())) {
                    WingmanException("Your Anthropic account is out of credits. Add credit at platform.claude.com.", WingmanException.Kind.BILLING, e)
                } else {
                    WingmanException("Claude couldn't process this request: ${e.message.orEmpty()}", WingmanException.Kind.BAD_REQUEST, e)
                }
            is AnthropicIoException ->
                WingmanException("Couldn't reach Claude. Check your internet connection.", WingmanException.Kind.NETWORK, e)
            is AnthropicServiceException ->
                WingmanException("Claude is having trouble right now (error ${e.statusCode()}). Try again in a moment.", WingmanException.Kind.SERVER, e)
            is AnthropicException ->
                WingmanException("Something went wrong talking to Claude: ${e.message.orEmpty()}", WingmanException.Kind.OTHER, e)
            else ->
                WingmanException("Something went wrong: ${e.message ?: e.javaClass.simpleName}", WingmanException.Kind.OTHER, e)
        }
    }
}
