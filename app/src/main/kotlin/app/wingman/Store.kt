package app.wingman

import android.content.Context
import app.wingman.core.ClaudeModel
import app.wingman.core.MatchMemory
import app.wingman.core.SuggestRequest
import app.wingman.core.Tone
import app.wingman.core.UserProfile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything Wingman remembers, in this app's private storage on the phone: your API key,
 * settings, your profile and notes per match. Excluded from backups (see data_extraction_rules.xml).
 */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("wingman", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("api_key", "").orEmpty()
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    var model: ClaudeModel
        get() = ClaudeModel.of(prefs.getString("model", null))
        set(value) = prefs.edit().putString("model", value.id).apply()

    var replyCount: Int
        get() = prefs.getInt("reply_count", 4).coerceIn(3, 5)
        set(value) = prefs.edit().putInt("reply_count", value.coerceIn(3, 5)).apply()

    var tone: Tone
        get() = Tone.of(prefs.getString("tone", null))
        set(value) = prefs.edit().putString("tone", value.name).apply()

    var towardDate: Boolean
        get() = prefs.getBoolean("toward_date", false)
        set(value) = prefs.edit().putBoolean("toward_date", value).apply()

    var thinkHarder: Boolean
        get() = prefs.getBoolean("think_harder", false)
        set(value) = prefs.edit().putBoolean("think_harder", value).apply()

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean("bubble_enabled", true)
        set(value) = prefs.edit().putBoolean("bubble_enabled", value).apply()

    /** Where the bubble sits: which edge, and how far down the screen (0..1). */
    var bubbleOnLeft: Boolean
        get() = prefs.getBoolean("bubble_left", false)
        set(value) = prefs.edit().putBoolean("bubble_left", value).apply()

    var bubbleY: Float
        get() = prefs.getFloat("bubble_y", 0.32f)
        set(value) = prefs.edit().putFloat("bubble_y", value.coerceIn(0.05f, 0.9f)).apply()

    var me: UserProfile
        get() = UserProfile(
            about = prefs.getString("me_about", "").orEmpty(),
            style = prefs.getString("me_style", "").orEmpty(),
            examples = prefs.getString("me_examples", "").orEmpty(),
        )
        set(value) = prefs.edit()
            .putString("me_about", value.about)
            .putString("me_style", value.style)
            .putString("me_examples", value.examples)
            .apply()

    fun defaultRequest() = SuggestRequest(count = replyCount, tone = tone, towardDate = towardDate, thinkHarder = thinkHarder)

    /** Estimated spend in USD, kept in micro-dollars so it adds up exactly. */
    val spend: Double get() = prefs.getLong("spend_micros", 0L) / 1_000_000.0
    val reads: Int get() = prefs.getInt("reads", 0)

    fun addSpend(usd: Double) {
        prefs.edit()
            .putLong("spend_micros", prefs.getLong("spend_micros", 0L) + Math.round(usd * 1_000_000))
            .putInt("reads", reads + 1)
            .apply()
    }

    fun resetSpend() = prefs.edit().remove("spend_micros").remove("reads").apply()

    fun memory(key: String?): MatchMemory? {
        if (key == null) return null
        val item = matches().optJSONObject(key) ?: return null
        val hooks = item.optJSONArray("hooks")
        return MatchMemory(
            name = item.optString("name"),
            notes = item.optString("notes"),
            summary = item.optString("summary"),
            hooks = if (hooks == null) emptyList() else (0 until hooks.length()).map { hooks.optString(it) }.filter { it.isNotBlank() },
        )
    }

    fun saveMemory(key: String, memory: MatchMemory) {
        val all = matches()
        all.put(
            key,
            JSONObject()
                .put("name", memory.name)
                .put("notes", memory.notes)
                .put("summary", memory.summary)
                .put("hooks", JSONArray(memory.hooks)),
        )
        prefs.edit().putString("matches", all.toString()).apply()
    }

    val matchCount: Int get() = matches().length()

    fun clearMatches() = prefs.edit().remove("matches").apply()

    fun clearAll() = prefs.edit().clear().apply()

    private fun matches(): JSONObject = try {
        JSONObject(prefs.getString("matches", null) ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }
}
