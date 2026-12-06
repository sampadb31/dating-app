package app.wingman.core

/** What the user tells Wingman about themselves, so replies sound like them. */
data class UserProfile(
    /** Job, city, interests, what they're looking for. */
    val about: String = "",
    /** How they text: length, capitalization, emoji, humor. */
    val style: String = "",
    /** Messages they've sent before, one per line. */
    val examples: String = "",
) {
    val exampleList: List<String> get() = examples.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val isEmpty: Boolean get() = about.isBlank() && style.isBlank() && exampleList.isEmpty()

    /** Folds what Claude learned from a screen into the profile, keeping what the user wrote where it matters. */
    fun learn(learned: AboutMe, mode: LearnMode): UserProfile {
        val interestsLine = if (learned.interests.isNotEmpty()) "Interests: " + learned.interests.joinToString(", ") else ""
        val learnedAbout = listOf(learned.about, interestsLine).filter { it.isNotBlank() }.joinToString("\n")
        val newAbout = when {
            learnedAbout.isBlank() -> about
            mode == LearnMode.PROFILE || about.isBlank() -> learnedAbout
            else -> about
        }
        val newExamples = (learned.examples + exampleList).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(12)
        return copy(about = newAbout, style = learned.style.ifBlank { style }, examples = newExamples.joinToString("\n"))
    }
}

/** Notes Wingman keeps about one match: a profile analysis and the user's own notes. */
data class MatchMemory(
    val name: String,
    val notes: String = "",
    val summary: String = "",
    val hooks: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = notes.isBlank() && summary.isBlank() && hooks.isEmpty()
}

/** Key for a match's saved notes, per app and case-insensitive, or null without a name. */
fun matchKey(app: DatingApp?, name: String?): String? {
    val clean = name?.trim()?.lowercase().orEmpty()
    return if (clean.isEmpty()) null else "${app?.id ?: "other"}:$clean"
}

enum class Tone(val label: String, val hint: String) {
    BALANCED("Balanced", "a mix of approaches: one playful, one curious, one sincere, and so on"),
    PLAYFUL("Playful", "light, funny and teasing"),
    FLIRTY("Flirty", "confident and flirty, but tasteful"),
    CHILL("Chill", "relaxed and low-effort, short texts"),
    ;

    companion object {
        fun of(name: String?): Tone = entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

enum class Tweak(val label: String, val instruction: String) {
    SHORTER("Shorter", "Make it shorter and punchier."),
    FUNNIER("Funnier", "Make it funnier."),
    BOLDER("Bolder", "Make it a bit bolder and more confident."),
    SOFTER("Softer", "Make it softer and warmer."),
    DIFFERENT("New angle", "Write a fresh alternative with a different angle."),
}

/** What the user asked for when they requested replies. */
data class SuggestRequest(
    val count: Int = 4,
    val tone: Tone = Tone.BALANCED,
    val towardDate: Boolean = false,
    /** Optional: what the user wants to get across, e.g. "I'm free Saturday". */
    val intent: String = "",
    /** Slower, slightly better replies (medium effort instead of low). */
    val thinkHarder: Boolean = false,
)

enum class LearnMode {
    /** The screen shows the user's own dating profile. */
    PROFILE,

    /** The screen shows a chat with the user's own messages on the right. */
    STYLE,
}
