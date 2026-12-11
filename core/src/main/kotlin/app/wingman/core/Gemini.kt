package app.wingman.core

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Duration

/** The Google Gemini models Wingman offers. Prices are USD per million tokens, used only for the spend counter. */
enum class GeminiModel(
    val id: String,
    val label: String,
    val inputPerMillion: Double,
    val outputPerMillion: Double,
    val supportsThinking: Boolean,
) {
    GEMINI_4_FLASH("gemini-4-hydrogen", "Gemini 4 Flash (best replies)", 0.30, 2.50, true),
    GEMINI_3_5_FLASH_LITE("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite (fastest & cheapest)", 0.10, 0.40, false),
    ;

    companion object {
        val DEFAULT = GEMINI_4_FLASH
        fun of(id: String?): GeminiModel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

data class TokenUsage(val input: Long, val output: Long, val cacheRead: Long = 0)

/** Estimated cost in USD. A model Wingman doesn't list is priced like [requested]. */
fun costOf(modelId: String, usage: TokenUsage, requested: GeminiModel = GeminiModel.DEFAULT): Double {
    val price = GeminiModel.entries.firstOrNull { it.id == modelId } ?: requested
    val uncachedInput = (usage.input - usage.cacheRead).coerceAtLeast(0L)
    val effectiveInput = uncachedInput + usage.cacheRead * 0.25
    return (effectiveInput * price.inputPerMillion + usage.output * price.outputPerMillion) / 1_000_000
}

/** An error with a message that can be shown to the user as is. */
class WingmanException(message: String, val kind: Kind, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind { NO_KEY, AUTH, BILLING, RATE, BAD_REQUEST, NETWORK, SERVER, REFUSAL, CUT_OFF, PARSE, OTHER }
}

/** A parsed answer plus which model wrote it and roughly what it cost. */
data class Answer<T>(val data: T, val model: String, val cost: Double)

/**
 * Calls Google Gemini directly via the v1beta REST API. Each call sends one user turn
 * (screenshot + screen text + the user's profile) and gets back JSON matching a schema in [Schemas].
 * Calls block, so run them off the main thread.
 */
class GeminiService(
    apiKey: String,
    val model: GeminiModel = GeminiModel.DEFAULT,
    baseUrl: String = DEFAULT_BASE_URL,
    private val maxRetries: Int = 2,
    timeout: Duration = Duration.ofSeconds(120),
) : AutoCloseable {
    private val key: String = apiKey.trim()
    private val rootUrl: String = baseUrl.trimEnd('/')
    private val mapper = ObjectMapper()
    private val client: OkHttpClient

    init {
        if (key.isEmpty()) {
            throw WingmanException("Add your Google Gemini API key in Wingman's settings first.", WingmanException.Kind.NO_KEY)
        }
        client = OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(30))
            .readTimeout(timeout)
            .writeTimeout(Duration.ofSeconds(30))
            .build()
    }

    fun suggest(me: UserProfile, memory: MatchMemory?, screen: CapturedScreen, request: SuggestRequest): Answer<Suggestions> {
        val text = listOf(
            Prompts.describeMe(me),
            Prompts.describeMemory(memory),
            Prompts.describeScreen(screen),
            Prompts.suggestTask(request),
        ).filter { it.isNotBlank() }.joinToString("\n\n")
        val thinkingLevel = if (request.thinkHarder) "HIGH" else "LOW"
        return call(imageParts(screen) + textPart(text), Schemas.SUGGEST, thinkingLevel, Results::suggestions)
    }

    /** [screens] are the parts of one profile, in the order the user added them. */
    fun analyzeProfile(me: UserProfile, screens: List<CapturedScreen>): Answer<ProfileAnalysis> {
        require(screens.isNotEmpty()) { "No screens to analyze" }
        val parts = mutableListOf<Map<String, Any>>()
        screens.forEachIndexed { i, screen ->
            parts += imageParts(screen)
            parts += textPart(Prompts.describeScreen(screen, i + 1, screens.size))
        }
        parts += textPart(Prompts.describeMe(me) + "\n\n" + Prompts.profileTask(screens.size))
        return call(parts, Schemas.PROFILE, "MEDIUM", Results::profile)
    }

    fun learnMe(screen: CapturedScreen, mode: LearnMode): Answer<AboutMe> {
        val text = Prompts.describeScreen(screen) + "\n\n" + Prompts.meTask(mode)
        return call(imageParts(screen) + textPart(text), Schemas.ME, "MEDIUM", Results::aboutMe)
    }

    /** Rewrites one reply. Pass a [tweak], or null and a [custom] instruction. */
    fun tweak(me: UserProfile, reply: String, tweak: Tweak?, custom: String, conversation: List<ChatLine>): Answer<String> {
        val text = Prompts.describeMe(me) + "\n\n" + Prompts.tweakTask(reply, tweak, custom, conversation)
        return call(listOf(textPart(text)), Schemas.TWEAK, "LOW", Results::tweak)
    }

    override fun close() {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun <T> call(
        parts: List<Map<String, Any>>,
        schema: Map<String, Any>,
        thinkingLevel: String,
        parse: (JsonNode) -> T,
    ): Answer<T> {
        val generationConfig = linkedMapOf<String, Any>(
            "responseMimeType" to "application/json",
            "responseSchema" to schema,
        )
        if (model.supportsThinking) {
            generationConfig["thinkingConfig"] = mapOf("thinkingLevel" to thinkingLevel)
        }

        val payload = linkedMapOf<String, Any>(
            "systemInstruction" to mapOf("parts" to listOf(mapOf("text" to Prompts.SYSTEM))),
            "contents" to listOf(mapOf("role" to "user", "parts" to parts)),
            "generationConfig" to generationConfig,
        )

        val requestBody = mapper.writeValueAsString(payload).toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder()
            .url("$rootUrl/v1beta/models/${model.id}:generateContent")
            .header("x-goog-api-key", key)
            .header("User-Agent", "aistudio-build")
            .post(requestBody)
            .build()

        val root = executeWithRetry(request)
        val candidate = root.get("candidates")?.takeIf { it.isArray && it.size() > 0 }?.get(0)
        val finishReason = candidate?.get("finishReason")?.asText().orEmpty()
        when (finishReason) {
            "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" ->
                throw WingmanException("Gemini declined to help with this one. Try rewording what you want to say.", WingmanException.Kind.REFUSAL)
            "MAX_TOKENS" ->
                throw WingmanException("The answer got cut off. Try again.", WingmanException.Kind.CUT_OFF)
        }
        val blockReason = root.get("promptFeedback")?.get("blockReason")?.asText().orEmpty()
        if (blockReason.isNotEmpty()) {
            throw WingmanException("Gemini declined to help with this one. Try rewording what you want to say.", WingmanException.Kind.REFUSAL)
        }

        val contentParts = candidate?.get("content")?.get("parts")
        val text = buildString {
            if (contentParts != null && contentParts.isArray) {
                for (p in contentParts) {
                    val t = p.get("text")?.takeIf { it.isTextual }?.asText()
                    if (t != null) append(t)
                }
            }
        }.trim()

        val json = try {
            mapper.readTree(text)
        } catch (e: Exception) {
            null
        }
        if (json == null || !json.isObject) {
            throw WingmanException("Gemini's answer wasn't in the expected format. Try again.", WingmanException.Kind.PARSE)
        }

        val usage = root.get("usageMetadata")
        val inputTokens = usage?.get("promptTokenCount")?.asLong() ?: 0L
        val outputTokens = usage?.get("candidatesTokenCount")?.asLong() ?: 0L
        val cachedTokens = usage?.get("cachedContentTokenCount")?.asLong() ?: 0L
        val servedBy = root.get("modelVersion")?.takeIf { it.isTextual }?.asText()?.ifBlank { null } ?: model.id
        val cost = costOf(servedBy, TokenUsage(input = inputTokens, output = outputTokens, cacheRead = cachedTokens), requested = model)
        return Answer(parse(json), servedBy, cost)
    }

    private fun executeWithRetry(request: Request): JsonNode {
        var attempt = 0
        while (true) {
            try {
                client.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return try {
                            mapper.readTree(bodyText)
                        } catch (e: Exception) {
                            throw WingmanException("Gemini's answer wasn't in the expected format. Try again.", WingmanException.Kind.PARSE, e)
                        }
                    }
                    if (response.code in 500..599 && attempt < maxRetries) {
                        attempt++
                        Thread.sleep(500L * (1L shl (attempt - 1)))
                        continue
                    }
                    throw httpError(response.code, bodyText)
                }
            } catch (e: WingmanException) {
                throw e
            } catch (e: IOException) {
                if (attempt < maxRetries) {
                    attempt++
                    Thread.sleep(500L * (1L shl (attempt - 1)))
                    continue
                }
                throw WingmanException("Couldn't reach Gemini. Check your internet connection.", WingmanException.Kind.NETWORK, e)
            }
        }
    }

    private fun httpError(code: Int, body: String): WingmanException {
        val parsed = try {
            mapper.readTree(body).get("error")
        } catch (_: Exception) {
            null
        }
        val status = parsed?.get("status")?.asText().orEmpty()
        val message = parsed?.get("message")?.asText().orEmpty().ifBlank { body.take(200) }
        val combined = "$status $message"

        return when {
            code == 401 || code == 403 || KEY_WORDS.containsMatchIn(combined) ->
                WingmanException("Your Google Gemini API key was rejected. Paste it again in Wingman's settings.", WingmanException.Kind.AUTH)
            code == 402 || BILLING_WORDS.containsMatchIn(combined) ->
                WingmanException("Your Google AI billing/quota needs attention. Check your account at aistudio.google.com.", WingmanException.Kind.BILLING)
            code == 429 || status == "RESOURCE_EXHAUSTED" ->
                WingmanException("Too many requests right now. Wait a minute and try again.", WingmanException.Kind.RATE)
            code == 404 || status == "NOT_FOUND" ->
                WingmanException("That Gemini model isn't available for this key. Pick another model in Wingman's settings.", WingmanException.Kind.BAD_REQUEST)
            code in 400..499 ->
                WingmanException("Gemini couldn't process this request: $message", WingmanException.Kind.BAD_REQUEST)
            code in 500..599 ->
                WingmanException("Gemini is having trouble right now (error $code). Try again in a moment.", WingmanException.Kind.SERVER)
            else ->
                WingmanException("Something went wrong talking to Gemini (error $code).", WingmanException.Kind.OTHER)
        }
    }

    private fun imageParts(screen: CapturedScreen): List<Map<String, Any>> {
        val data = screen.screenshotBase64 ?: return emptyList()
        return listOf(
            mapOf(
                "inlineData" to mapOf(
                    "mimeType" to "image/jpeg",
                    "data" to data,
                ),
            ),
        )
    }

    private fun textPart(text: String): Map<String, Any> = mapOf("text" to text)

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val KEY_WORDS = Regex("API_KEY_INVALID|API key not valid|PERMISSION_DENIED|UNAUTHENTICATED", RegexOption.IGNORE_CASE)
        private val BILLING_WORDS = Regex("billing|credit|payment required", RegexOption.IGNORE_CASE)

        fun friendlyError(e: Throwable): WingmanException = when (e) {
            is WingmanException -> e
            is IOException -> WingmanException("Couldn't reach Gemini. Check your internet connection.", WingmanException.Kind.NETWORK, e)
            else -> WingmanException("Something went wrong: ${e.message ?: e.javaClass.simpleName}", WingmanException.Kind.OTHER, e)
        }
    }
}
