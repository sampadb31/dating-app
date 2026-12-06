package app.wingman.core

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks the exact requests Wingman sends to the Claude API, against a local mock server. No network, no key. */
class ClaudeServiceTest {
    private val mapper = ObjectMapper()
    private lateinit var server: MockWebServer

    private val screen = CapturedScreen(
        app = DatingApp.BUMBLE,
        width = 1080,
        height = 2400,
        text = "Screen: 1080x2400 px\n\n## Area 1: scrolling\ny380 L 6-65% | Pani puri or biryani?",
        screenshotBase64 = "/9j/AAAA",
        title = "Ananya",
    )

    private val suggestJson = """
        {"page_type":"chat","match_name":"Ananya",
         "conversation":[{"from":"match","text":"Pani puri or biryani?"},{"from":"me","text":"glad someone appreciates my humor"}],
         "stage":"your_turn",
         "read":{"interest":"high","vibe":"playful","summary":"Going well.","tip":"Answer her question."},
         "replies":[{"label":"Playful","text":"biryani, obviously","why":"Picks a side."},{"label":"Empty","text":"","why":"dropped"}],
         "caution":""}
    """.trimIndent()

    @BeforeTest
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun stop() = server.shutdown()

    private fun service(model: ClaudeModel = ClaudeModel.OPUS_5_5) =
        ClaudeService("test-key", model, baseUrl = server.url("/").toString().trimEnd('/'), maxRetries = 0)

    private fun reply(text: String, stopReason: String = "end_turn", model: String = "claude-opus-5-5"): MockResponse {
        val body = mapOf(
            "id" to "msg_test",
            "type" to "message",
            "role" to "assistant",
            "model" to model,
            "content" to listOf(mapOf("type" to "text", "text" to text)),
            "stop_reason" to stopReason,
            "stop_sequence" to null,
            "usage" to mapOf("input_tokens" to 1000, "output_tokens" to 200),
        )
        return MockResponse().setHeader("content-type", "application/json").setBody(mapper.writeValueAsString(body))
    }

    private fun error(code: Int, type: String, message: String) = MockResponse()
        .setResponseCode(code)
        .setHeader("content-type", "application/json")
        .setBody(mapper.writeValueAsString(mapOf("type" to "error", "error" to mapOf("type" to type, "message" to message))))

    private fun sentBody(): Pair<JsonNode, okhttp3.mockwebserver.RecordedRequest> {
        val request = server.takeRequest()
        return mapper.readTree(request.body.readUtf8()) to request
    }

    @Test
    fun `suggest sends screenshot, screen text and profile with structured output, low effort and fallbacks`() {
        server.enqueue(reply(suggestJson))
        val answer = service().suggest(
            UserProfile(about = "Engineer in Pune"),
            MatchMemory(name = "Ananya", notes = "likes treks"),
            screen,
            SuggestRequest(count = 4, tone = Tone.PLAYFUL, intent = "free Saturday"),
        )

        val (body, request) = sentBody()
        assertTrue(request.path!!.startsWith("/v1/messages"), request.path)
        assertEquals("Bearer test-key", request.getHeader("authorization"))
        assertTrue(request.getHeader("anthropic-beta").orEmpty().contains("server-side-fallback-2026-07-01"))

        assertEquals("claude-opus-5-5", body["model"].asText())
        assertEquals(16000, body["max_tokens"].asInt())
        assertEquals("default", body["fallbacks"].asText())
        assertEquals("low", body["output_config"]["effort"].asText())
        assertEquals("json_schema", body["output_config"]["format"]["type"].asText())
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.SUGGEST), body["output_config"]["format"]["schema"])
        assertTrue(body["system"].asText().contains("never send anything yourself"))
        assertFalse(body.has("thinking"), "Opus 5.5 always thinks; effort is the only control")

        val message = body["messages"][0]
        assertEquals("user", message["role"].asText())
        val content = message["content"]
        assertEquals(2, content.size())
        assertEquals("image", content[0]["type"].asText())
        assertEquals("base64", content[0]["source"]["type"].asText())
        assertEquals("image/jpeg", content[0]["source"]["media_type"].asText())
        assertEquals("/9j/AAAA", content[0]["source"]["data"].asText())
        val text = content[1]["text"].asText()
        assertTrue("<user_profile>" in text && "Engineer in Pune" in text, text)
        assertTrue("<saved_notes about=\"Ananya\">" in text && "likes treks" in text, text)
        assertTrue("<screen app=\"Bumble\">" in text && "Pani puri or biryani?" in text, text)
        assertTrue("write 4 reply options" in text && "free Saturday" in text && "light, funny and teasing" in text, text)
        assertTrue(text.indexOf("<user_profile>") < text.indexOf("<screen") && text.indexOf("<screen") < text.indexOf("<request>"))

        val s = answer.data
        assertEquals("chat", s.pageType)
        assertEquals("Ananya", s.matchName)
        assertEquals(listOf(false, true), s.conversation.map { it.fromMe })
        assertEquals(listOf("biryani, obviously"), s.replies.map { it.text }, "empty replies are dropped")
        assertEquals("high", s.read.interest)
        assertEquals("claude-opus-5-5", answer.model)
        assertEquals((1000 * 4.0 + 200 * 20.0) / 1e6, answer.cost, 1e-12)
    }

    @Test
    fun `think harder uses medium effort`() {
        server.enqueue(reply(suggestJson))
        service().suggest(UserProfile(), null, screen, SuggestRequest(thinkHarder = true))
        val (body, _) = sentBody()
        assertEquals("medium", body["output_config"]["effort"].asText())
        assertFalse(body["messages"][0]["content"][1]["text"].asText().contains("<saved_notes"))
    }

    @Test
    fun `haiku gets no fallbacks and no screenshot means a text-only request`() {
        server.enqueue(reply(suggestJson, model = "claude-haiku-5-5"))
        val answer = service(ClaudeModel.HAIKU_5_5).suggest(UserProfile(), null, screen.copy(screenshotBase64 = null), SuggestRequest())
        val (body, request) = sentBody()
        assertEquals("claude-haiku-5-5", body["model"].asText())
        assertFalse(body.has("fallbacks"))
        assertFalse(request.getHeader("anthropic-beta").orEmpty().contains("server-side-fallback"))
        val content = body["messages"][0]["content"]
        assertEquals(1, content.size())
        assertTrue(content[0]["text"].asText().contains("No screenshot this time"))
        assertEquals((1000 * 0.1 + 200 * 0.5) / 1e6, answer.cost, 1e-12)
    }

    @Test
    fun `profile analysis sends every part in order with medium effort`() {
        server.enqueue(
            reply(
                """{"name":"Ananya","age":"26","summary":"Designer.","vibe":"witty","interests":["treks"],
                    "hooks":[{"detail":"ridge photo","source":"photo","angle":"ask where"}],
                    "common_ground":["treks"],"avoid":["looks"],"openers":[{"text":"where was that ridge?","why":"specific"}]}""",
            ),
        )
        val parts = listOf(screen, screen.copy(screenshotBase64 = null, text = "second part"))
        val answer = service().analyzeProfile(UserProfile(), parts)
        val (body, _) = sentBody()
        assertEquals("medium", body["output_config"]["effort"].asText())
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.PROFILE), body["output_config"]["format"]["schema"])
        val types = body["messages"][0]["content"].map { it["type"].asText() }
        assertEquals(listOf("image", "text", "text", "text"), types)
        val content = body["messages"][0]["content"]
        assertTrue(content[1]["text"].asText().contains("part=\"1 of 2\""))
        assertTrue(content[2]["text"].asText().contains("part=\"2 of 2\"") && content[2]["text"].asText().contains("second part"))
        assertTrue(content[3]["text"].asText().contains("these 2 screens"))
        assertEquals("ridge photo", answer.data.hooks.single().detail)
        assertEquals(listOf("ridge photo"), answer.data.toMemory().hooks)
    }

    @Test
    fun `learn and tweak use their own schemas`() {
        server.enqueue(reply("""{"about":"Engineer","interests":["football"],"style":"short","examples":["haha ok"]}"""))
        val me = service().learnMe(screen, LearnMode.STYLE)
        assertEquals("short", me.data.style)
        val (learnBody, _) = sentBody()
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.ME), learnBody["output_config"]["format"]["schema"])
        assertEquals("medium", learnBody["output_config"]["effort"].asText())

        server.enqueue(reply("""{"text":"biryani. not up for debate"}"""))
        val tweaked = service().tweak(UserProfile(), "biryani", Tweak.BOLDER, "", listOf(ChatLine(false, "Pani puri or biryani?")))
        assertEquals("biryani. not up for debate", tweaked.data)
        val (tweakBody, _) = sentBody()
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.TWEAK), tweakBody["output_config"]["format"]["schema"])
        assertEquals("low", tweakBody["output_config"]["effort"].asText())
        assertEquals(1, tweakBody["messages"][0]["content"].size(), "tweaks don't resend the screenshot")
    }

    @Test
    fun `a fallback model's answer is accepted and priced like the requested model`() {
        server.enqueue(reply(suggestJson, model = "claude-opus-4-8"))
        val answer = service().suggest(UserProfile(), null, screen, SuggestRequest())
        assertEquals("claude-opus-4-8", answer.model)
        assertEquals((1000 * 4.0 + 200 * 20.0) / 1e6, answer.cost, 1e-12)
    }

    private fun failure(response: MockResponse): WingmanException {
        server.enqueue(response)
        return assertFailsWith<WingmanException> { service().suggest(UserProfile(), null, screen, SuggestRequest()) }
    }

    @Test
    fun `refusals and cut-off answers become clear errors`() {
        assertEquals(WingmanException.Kind.REFUSAL, failure(reply("", stopReason = "refusal")).kind)
        assertEquals(WingmanException.Kind.CUT_OFF, failure(reply("{\"page_type\":", stopReason = "max_tokens")).kind)
        assertEquals(WingmanException.Kind.PARSE, failure(reply("not json")).kind)
    }

    @Test
    fun `api errors become messages the user can act on`() {
        val auth = failure(error(401, "authentication_error", "invalid x-api-key"))
        assertEquals(WingmanException.Kind.AUTH, auth.kind)
        assertTrue("API key was rejected" in auth.message!!)

        val billing = failure(error(400, "invalid_request_error", "Your credit balance is too low to access the Anthropic API."))
        assertEquals(WingmanException.Kind.BILLING, billing.kind)

        val bad = failure(error(400, "invalid_request_error", "messages: something odd"))
        assertEquals(WingmanException.Kind.BAD_REQUEST, bad.kind)

        assertEquals(WingmanException.Kind.RATE, failure(error(429, "rate_limit_error", "slow down")).kind)
        val overloaded = failure(error(529, "overloaded_error", "Overloaded"))
        assertEquals(WingmanException.Kind.SERVER, overloaded.kind)
        assertTrue("529" in overloaded.message!!)
    }

    @Test
    fun `network failures say so`() {
        val e = failure(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertEquals(WingmanException.Kind.NETWORK, e.kind)
    }

    @Test
    fun `a missing key fails before any request`() {
        val e = assertFailsWith<WingmanException> { ClaudeService(" ") }
        assertEquals(WingmanException.Kind.NO_KEY, e.kind)
        assertEquals(0, server.requestCount)
        assertNull(server.takeRequest(10, java.util.concurrent.TimeUnit.MILLISECONDS))
    }
}
