package app.wingman.core

import com.fasterxml.jackson.databind.JsonNode

data class ChatLine(val fromMe: Boolean, val text: String)

data class ChatRead(val interest: String, val vibe: String, val summary: String, val tip: String)

data class Reply(val label: String, val text: String, val why: String)

/** Reply suggestions for the open chat (or openers for an open profile). */
data class Suggestions(
    /** "chat", "profile" or "other". */
    val pageType: String,
    val matchName: String,
    val conversation: List<ChatLine>,
    /** "opener", "your_turn", "waiting_on_match" or "stalled". */
    val stage: String,
    val read: ChatRead,
    val replies: List<Reply>,
    val caution: String,
)

data class Hook(val detail: String, val source: String, val angle: String)

data class Opener(val text: String, val why: String)

data class ProfileAnalysis(
    val name: String,
    val age: String,
    val summary: String,
    val vibe: String,
    val interests: List<String>,
    val hooks: List<Hook>,
    val commonGround: List<String>,
    val avoid: List<String>,
    val openers: List<Opener>,
) {
    fun toMemory(notes: String = "") = MatchMemory(name = name, notes = notes, summary = summary, hooks = hooks.map { it.detail })
}

/** What Claude learned about the user from their profile or their messages. */
data class AboutMe(val about: String, val interests: List<String>, val style: String, val examples: List<String>)

/** Reads Claude's JSON answers. Missing or mistyped fields become empty, so a sparse answer never crashes the app. */
object Results {
    fun suggestions(json: JsonNode): Suggestions {
        val read = json.get("read")?.takeIf { it.isObject }
        return Suggestions(
            pageType = json.str("page_type").ifEmpty { "other" },
            matchName = json.str("match_name"),
            conversation = json.objects("conversation")
                .map { ChatLine(fromMe = it.str("from") == "me", text = it.str("text")) }
                .filter { it.text.isNotEmpty() },
            stage = json.str("stage"),
            read = ChatRead(
                interest = read?.str("interest").orEmpty().ifEmpty { "unclear" },
                vibe = read?.str("vibe").orEmpty(),
                summary = read?.str("summary").orEmpty(),
                tip = read?.str("tip").orEmpty(),
            ),
            replies = json.objects("replies")
                .map { Reply(label = it.str("label"), text = it.str("text"), why = it.str("why")) }
                .filter { it.text.isNotEmpty() },
            caution = json.str("caution"),
        )
    }

    fun profile(json: JsonNode) = ProfileAnalysis(
        name = json.str("name"),
        age = json.str("age"),
        summary = json.str("summary"),
        vibe = json.str("vibe"),
        interests = json.strings("interests"),
        hooks = json.objects("hooks")
            .map { Hook(detail = it.str("detail"), source = it.str("source"), angle = it.str("angle")) }
            .filter { it.detail.isNotEmpty() },
        commonGround = json.strings("common_ground"),
        avoid = json.strings("avoid"),
        openers = json.objects("openers")
            .map { Opener(text = it.str("text"), why = it.str("why")) }
            .filter { it.text.isNotEmpty() },
    )

    fun aboutMe(json: JsonNode) = AboutMe(
        about = json.str("about"),
        interests = json.strings("interests"),
        style = json.str("style"),
        examples = json.strings("examples"),
    )

    fun tweak(json: JsonNode): String = json.str("text")

    private fun JsonNode.str(name: String): String = get(name)?.takeIf { it.isTextual }?.asText()?.trim().orEmpty()

    private fun JsonNode.objects(name: String): List<JsonNode> =
        get(name)?.takeIf { it.isArray }?.filter { it.isObject }.orEmpty()

    private fun JsonNode.strings(name: String): List<String> =
        get(name)?.takeIf { it.isArray }?.filter { it.isTextual }?.map { it.asText().trim() }?.filter { it.isNotEmpty() }.orEmpty()
}
