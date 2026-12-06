package app.wingman.core

/**
 * JSON schemas for structured outputs, so every answer from Claude is valid JSON of the expected
 * shape. Every object is closed (additionalProperties: false) and lists all its keys as required.
 * Same schemas as the browser version.
 */
object Schemas {
    private fun str(description: String? = null): Map<String, Any> =
        if (description == null) mapOf("type" to "string") else mapOf("type" to "string", "description" to description)

    private fun oneOf(values: List<String>, description: String? = null): Map<String, Any> =
        buildMap {
            put("type", "string")
            put("enum", values)
            if (description != null) put("description", description)
        }

    private fun list(items: Map<String, Any>, description: String? = null): Map<String, Any> =
        buildMap {
            put("type", "array")
            put("items", items)
            if (description != null) put("description", description)
        }

    private fun obj(vararg properties: Pair<String, Map<String, Any>>): Map<String, Any> = linkedMapOf(
        "type" to "object",
        "additionalProperties" to false,
        "required" to properties.map { it.first },
        "properties" to linkedMapOf(*properties),
    )

    val SUGGEST: Map<String, Any> = obj(
        "page_type" to oneOf(
            listOf("chat", "profile", "other"),
            "chat: a conversation is open, even an empty one. profile: a profile is shown with no conversation. other: anything else.",
        ),
        "match_name" to str("The match's first name as shown on screen, or an empty string if you can't tell."),
        "conversation" to list(
            obj(
                "from" to oneOf(listOf("me", "match")),
                "text" to str("The message text exactly as shown. For a photo, GIF or voice note write [photo], [GIF] or [voice note]."),
            ),
            "The open conversation, oldest first, at most the last 30 messages. Leave out timestamps, read receipts and app notices.",
        ),
        "stage" to oneOf(
            listOf("opener", "your_turn", "waiting_on_match", "stalled"),
            "opener: no messages yet. your_turn: the match sent the last message. waiting_on_match: the user sent the last message recently. stalled: the chat has gone quiet.",
        ),
        "read" to obj(
            "interest" to oneOf(listOf("high", "medium", "low", "unclear"), "How interested the match seems, judged from their messages."),
            "vibe" to str("A few words on the match's tone, e.g. 'playful, quick replies'."),
            "summary" to str("One or two sentences on where the conversation stands."),
            "tip" to str("One concrete coaching tip for the user's next message."),
        ),
        "replies" to list(
            obj(
                "label" to str("Two or three words naming the approach, e.g. 'Playful tease'."),
                "text" to str("The message, exactly as the user would send it."),
                "why" to str("One short sentence on why it works."),
            ),
        ),
        "caution" to str("Empty string, or a short honest heads-up if the match seems uninterested or uncomfortable, or has asked to stop."),
    )

    val PROFILE: Map<String, Any> = obj(
        "name" to str("First name as shown, or empty."),
        "age" to str("Age if shown, or empty."),
        "summary" to str("Two sentences on who this person seems to be, based only on what they chose to share."),
        "vibe" to str("A few words."),
        "interests" to list(str()),
        "hooks" to list(
            obj(
                "detail" to str("A specific thing from the profile, e.g. 'surfing photo at a rocky beach'."),
                "source" to oneOf(listOf("photo", "prompt", "bio", "info", "other")),
                "angle" to str("How the user could bring it up in a message."),
            ),
        ),
        "common_ground" to list(str("Something the user and the match share, based on the user's profile.")),
        "avoid" to list(str("A line or topic likely to fall flat with this person.")),
        "openers" to list(
            obj(
                "text" to str("An opening message, exactly as the user would send it."),
                "why" to str("One short sentence on why it works."),
            ),
        ),
    )

    val ME: Map<String, Any> = obj(
        "about" to str("A short summary of the user: job, city, interests, what they're looking for. Only facts that are shown. Empty if this page shows nothing about the user."),
        "interests" to list(str()),
        "style" to str("How the user texts: message length, capitalization, punctuation, emoji, humor. Empty if there are no messages from the user on the page."),
        "examples" to list(str("A message the user sent, copied exactly.")),
    )

    val TWEAK: Map<String, Any> = obj(
        "text" to str("The rewritten message, exactly as the user would send it."),
    )
}
