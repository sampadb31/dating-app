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

/** Checks the exact requests Wingman sends to the Google Gemini API, against a local mock server. No network, no key. */
class GeminiServiceTest {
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

    private fun service(model: GeminiModel = GeminiModel.GEMINI_4_FLASH) =
        GeminiService("AIza-test-key", model, baseUrl = server.url("/").toString().trimEnd('/'), maxRetries = 0)

    private fun reply(text: String, finishReason: String = "STOP", modelVersion: String = "gemini-4-hydrogen"): MockResponse {
        val body = mapOf(
            "candidates" to listOf(
                mapOf(
                    "content" to mapOf("role" to "model", "parts" to listOf(mapOf("text" to text))),
                    "finishReason" to finishReason,
                ),
            ),
            "usageMetadata" to mapOf("promptTokenCount" to 1000, "candidatesTokenCount" to 200),
            "modelVersion" to modelVersion,
        )
        return MockResponse().setHeader("content-type", "application/json").setBody(mapper.writeValueAsString(body))
    }

    private fun error(code: Int, status: String, message: String) = MockResponse()
        .setResponseCode(code)
        .setHeader("content-type", "application/json")
        .setBody(mapper.writeValueAsString(mapOf("error" to mapOf("code" to code, "status" to status, "message" to message))))

    private fun sentBody(): Pair<JsonNode, okhttp3.mockwebserver.RecordedRequest> {
        val request = server.takeRequest()
        return mapper.readTree(request.body.readUtf8()) to request
    }

    @Test
    fun `suggest sends screenshot, screen text and profile with structured output and low thinking`() {
        server.enqueue(reply(suggestJson))
        val answer = service().suggest(
            UserProfile(about = "Engineer in Pune"),
            MatchMemory(name = "Ananya", notes = "likes treks"),
            screen,
            SuggestRequest(count = 4, tone = Tone.PLAYFUL, intent = "free Saturday"),
        )

        val (body, request) = sentBody()
        assertEquals("/v1beta/models/gemini-4-hydrogen:generateContent", request.path)
        assertEquals("AIza-test-key", request.getHeader("x-goog-api-key"))
        assertEquals("aistudio-build", request.getHeader("User-Agent"))

        val genConfig = body["generationConfig"]
        assertEquals("application/json", genConfig["responseMimeType"].asText())
        assertEquals("LOW", genConfig["thinkingConfig"]["thinkingLevel"].asText())
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.SUGGEST), genConfig["responseSchema"])
        assertTrue(body["systemInstruction"]["parts"][0]["text"].asText().contains("never send anything yourself"))

        val parts = body["contents"][0]["parts"]
        assertEquals(2, parts.size())
        assertEquals("image/jpeg", parts[0]["inlineData"]["mimeType"].asText())
        assertEquals("/9j/AAAA", parts[0]["inlineData"]["data"].asText())
        val text = parts[1]["text"].asText()
        assertTrue("<user_profile>" in text && "Engineer in Pune" in text, text)
        assertTrue("<saved_notes about=\"Ananya\">" in text && "likes treks" in text, text)
        assertTrue("<screen app=\"Bumble\">" in text && "Pani puri or biryani?" in text, text)
        assertTrue("write 4 reply options" in text && "free Saturday" in text && "light, funny and teasing" in text, text)

        val s = answer.data
        assertEquals("chat", s.pageType)
        assertEquals("Ananya", s.matchName)
        assertEquals(listOf(false, true), s.conversation.map { it.fromMe })
        assertEquals(listOf("biryani, obviously"), s.replies.map { it.text }, "empty replies are dropped")
        assertEquals("high", s.read.interest)
        assertEquals("gemini-4-hydrogen", answer.model)
        assertEquals((1000 * 0.30 + 200 * 2.50) / 1e6, answer.cost, 1e-12)
    }

    @Test
    fun `think harder uses high thinking level`() {
        server.enqueue(reply(suggestJson))
        service().suggest(UserProfile(), null, screen, SuggestRequest(thinkHarder = true))
        val (body, _) = sentBody()
        assertEquals("HIGH", body["generationConfig"]["thinkingConfig"]["thinkingLevel"].asText())
        assertFalse(body["contents"][0]["parts"][1]["text"].asText().contains("<saved_notes"))
    }

    @Test
    fun `flash lite omits thinkingConfig and no screenshot means text-only`() {
        server.enqueue(reply(suggestJson, modelVersion = "gemini-3.5-flash-lite"))
        val answer = service(GeminiModel.GEMINI_3_5_FLASH_LITE).suggest(
            UserProfile(),
            null,
            screen.copy(screenshotBase64 = null),
            SuggestRequest(),
        )
        val (body, request) = sentBody()
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", request.path)
        assertFalse(body["generationConfig"].has("thinkingConfig"))
        val parts = body["contents"][0]["parts"]
        assertEquals(1, parts.size())
        assertTrue(parts[0]["text"].asText().contains("No screenshot this time"))
        assertEquals((1000 * 0.10 + 200 * 0.40) / 1e6, answer.cost, 1e-12)
    }

    @Test
    fun `profile analysis sends every part in order with medium thinking`() {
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
        assertEquals("MEDIUM", body["generationConfig"]["thinkingConfig"]["thinkingLevel"].asText())
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.PROFILE), body["generationConfig"]["responseSchema"])
        val contentParts = body["contents"][0]["parts"]
        assertEquals(4, contentParts.size())
        assertTrue(contentParts[0].has("inlineData"))
        assertTrue(contentParts[1]["text"].asText().contains("part=\"1 of 2\""))
        assertTrue(contentParts[2]["text"].asText().contains("part=\"2 of 2\"") && contentParts[2]["text"].asText().contains("second part"))
        assertTrue(contentParts[3]["text"].asText().contains("these 2 screens"))
        assertEquals("ridge photo", answer.data.hooks.single().detail)
    }

    @Test
    fun `learn and tweak use their own schemas`() {
        server.enqueue(reply("""{"about":"Engineer","interests":["football"],"style":"short","examples":["haha ok"]}"""))
        val me = service().learnMe(screen, LearnMode.STYLE)
        assertEquals("short", me.data.style)
        val (learnBody, _) = sentBody()
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.ME), learnBody["generationConfig"]["responseSchema"])
        assertEquals("MEDIUM", learnBody["generationConfig"]["thinkingConfig"]["thinkingLevel"].asText())

        server.enqueue(reply("""{"text":"biryani. not up for debate"}"""))
        val tweaked = service().tweak(UserProfile(), "biryani", Tweak.BOLDER, "", listOf(ChatLine(false, "Pani puri or biryani?")))
        assertEquals("biryani. not up for debate", tweaked.data)
        val (tweakBody, _) = sentBody()
        assertEquals(mapper.valueToTree<JsonNode>(Schemas.TWEAK), tweakBody["generationConfig"]["responseSchema"])
        assertEquals("LOW", tweakBody["generationConfig"]["thinkingConfig"]["thinkingLevel"].asText())
        assertEquals(1, tweakBody["contents"][0]["parts"].size(), "tweaks don't resend the screenshot")
    }

    private fun failure(response: MockResponse): WingmanException {
        server.enqueue(response)
        return assertFailsWith<WingmanException> { service().suggest(UserProfile(), null, screen, SuggestRequest()) }
    }

    @Test
    fun `refusals and cut-off answers become clear errors`() {
        assertEquals(WingmanException.Kind.REFUSAL, failure(reply("", finishReason = "SAFETY")).kind)
        assertEquals(WingmanException.Kind.CUT_OFF, failure(reply("{\"page_type\":", finishReason = "MAX_TOKENS")).kind)
        assertEquals(WingmanException.Kind.PARSE, failure(reply("not json")).kind)
    }

    @Test
    fun `api errors become messages the user can act on`() {
        val auth = failure(error(400, "INVALID_ARGUMENT", "API key not valid. Please pass a valid API key."))
        assertEquals(WingmanException.Kind.AUTH, auth.kind)
        assertTrue("API key was rejected" in auth.message!!)

        val denied = failure(error(403, "PERMISSION_DENIED", "forbidden"))
        assertEquals(WingmanException.Kind.AUTH, denied.kind)

        assertEquals(WingmanException.Kind.RATE, failure(error(429, "RESOURCE_EXHAUSTED", "quota")).kind)

        val serverErr = failure(error(503, "UNAVAILABLE", "overloaded"))
        assertEquals(WingmanException.Kind.SERVER, serverErr.kind)
        assertTrue("503" in serverErr.message!!)
    }

    @Test
    fun `network failures say so`() {
        val e = failure(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertEquals(WingmanException.Kind.NETWORK, e.kind)
    }

    @Test
    fun `a missing key fails before any request`() {
        val e = assertFailsWith<WingmanException> { GeminiService(" ") }
        assertEquals(WingmanException.Kind.NO_KEY, e.kind)
        assertEquals(0, server.requestCount)
        assertNull(server.takeRequest(10, java.util.concurrent.TimeUnit.MILLISECONDS))
    }
}
