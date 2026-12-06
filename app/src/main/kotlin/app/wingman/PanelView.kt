package app.wingman

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import app.wingman.core.LearnMode
import app.wingman.core.ProfileAnalysis
import app.wingman.core.Reply
import app.wingman.core.SuggestRequest
import app.wingman.core.Suggestions
import app.wingman.core.Tone
import app.wingman.core.Tweak
import app.wingman.core.WingmanException

/** What the panel is showing. */
sealed interface PanelState {
    data class Loading(val message: String) : PanelState

    data class Failed(val message: String, val kind: WingmanException.Kind, val canRetry: Boolean) : PanelState

    data class Replies(
        val result: Suggestions,
        val replies: List<Reply>,
        val request: SuggestRequest,
        /** Index of the reply being rewritten, or -1. */
        val busy: Int,
        val footer: String,
        val matchName: String,
        val hasNotes: Boolean,
    ) : PanelState

    data class Profile(val analysis: ProfileAnalysis, val notes: String, val footer: String, val canGoBack: Boolean) : PanelState

    data class Menu(val canGoBack: Boolean) : PanelState

    data class Done(val title: String, val body: String) : PanelState
}

/** Everything the user can do in the panel. [PanelController] implements it. */
interface PanelActions {
    fun onClose()
    fun onRefresh()
    fun onRetry()
    fun onUse(text: String)
    fun onCopy(text: String)
    fun onTweak(index: Int, tweak: Tweak)
    fun onTone(tone: Tone)
    fun onToggleDate()
    fun onToggleThinkHarder()
    fun onAskIntent()
    fun onClearIntent()
    fun onAnalyzeProfile()
    fun onEditNotes()
    fun onMenu()
    fun onBack()
    fun onLearn(mode: LearnMode)
    fun onHideBubble()
    fun onOpenSettings()
}

/** The bottom sheet with suggestions. Shown over the dating app, or in a dialog for the demo. */
class PanelView(context: Context, private val actions: PanelActions) : FrameLayout(context) {
    private val ui = Ui(context)
    private val p = ui.p
    private val sheet: LinearLayout
    private val header: TextView
    private val scroll: ScrollView
    private val content: LinearLayout
    private var shown: PanelState? = null
    private var tweakOpen = -1
    private var readOpen = false

    init {
        setBackgroundColor(p.scrim)
        isClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener { actions.onClose() }

        val radius = ui.dp(22).toFloat()
        sheet = ui.vertical().apply {
            background = GradientDrawable().apply {
                setColor(p.surface)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            // Taps inside the sheet must not reach the scrim behind it, which closes the panel.
            isClickable = true
        }

        val bar = ui.row().apply { setPadding(ui.dp(14), ui.dp(8), ui.dp(6), ui.dp(4)) }
        bar.addView(
            ImageView(context).apply { setImageDrawable(IconDrawable(Icon.SPARKLE, p.accent, resources.displayMetrics.density, 0.4f)) },
            LinearLayout.LayoutParams(ui.dp(26), ui.dp(26)),
        )
        header = ui.text("Wingman", 17f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(ui.dp(8), 0, 0, 0)
        }
        bar.addView(header, ui.weight())
        bar.addView(icon(Icon.REFRESH, "Read the screen again") { actions.onRefresh() })
        bar.addView(icon(Icon.MORE, "More options") { actions.onMenu() })
        bar.addView(icon(Icon.CLOSE, "Close") { actions.onClose() })
        sheet.addView(bar)

        content = ui.vertical().apply { setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(28)) }
        scroll = ScrollView(context).apply {
            addView(content)
            isVerticalScrollBarEnabled = false
        }
        sheet.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val height = (resources.displayMetrics.heightPixels * 0.8).toInt()
        addView(sheet, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM))
    }

    private fun icon(kind: Icon, description: String, onClick: () -> Unit) = ImageView(context).apply {
        setImageDrawable(IconDrawable(kind, p.muted, resources.displayMetrics.density))
        contentDescription = description
        background = ui.pressable(android.graphics.Color.TRANSPARENT, 22)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ui.dp(44), ui.dp(44))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Slide the sheet up and fade the scrim in.
        sheet.translationY = (resources.displayMetrics.heightPixels * 0.3f)
        sheet.alpha = 0f
        sheet.animate().translationY(0f).alpha(1f).setDuration(200).start()
        requestFocus()
        // Android 13+ with predictive Back: the Back gesture arrives here instead of as a key press.
        if (Build.VERSION.SDK_INT >= 33) {
            findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback as OnBackInvokedCallback)
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= 33) {
            findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
        }
        super.onDetachedFromWindow()
    }

    private val backCallback: Any? = if (Build.VERSION.SDK_INT >= 33) OnBackInvokedCallback { goBack() } else null

    private fun goBack() {
        if (shown is PanelState.Menu || (shown as? PanelState.Profile)?.canGoBack == true) actions.onBack() else actions.onClose()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) goBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    fun render(state: PanelState) {
        val sameScreen = shown is PanelState.Replies && state is PanelState.Replies && (shown as PanelState.Replies).result === state.result
        if (!sameScreen) {
            tweakOpen = -1
            readOpen = false
        }
        val y = scroll.scrollY
        shown = state
        content.removeAllViews()
        when (state) {
            is PanelState.Loading -> renderLoading(state)
            is PanelState.Failed -> renderFailed(state)
            is PanelState.Replies -> renderReplies(state)
            is PanelState.Profile -> renderProfile(state)
            is PanelState.Menu -> renderMenu(state)
            is PanelState.Done -> renderDone(state)
        }
        if (sameScreen) scroll.post { scroll.scrollTo(0, y) } else scroll.scrollTo(0, 0)
    }

    private fun rerender() = shown?.let { render(it) }

    private fun renderLoading(state: PanelState.Loading) {
        header.text = "Wingman"
        val spinner = ProgressBar(context).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(p.accent)
        }
        content.add(spinner, 48, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        content.add(ui.text(state.message, 15f, p.muted).apply { gravity = Gravity.CENTER }, 16)
        content.add(ui.caption("This usually takes 5 to 20 seconds.").apply { gravity = Gravity.CENTER }, 6)
        content.add(ui.button("Cancel", ButtonStyle.OUTLINE) { actions.onClose() }, 24, ui.wrap().apply { gravity = Gravity.CENTER_HORIZONTAL })
    }

    private fun renderFailed(state: PanelState.Failed) {
        header.text = "Wingman"
        val card = ui.card(p.warnBg)
        card.add(ui.text(state.message, 15f, p.warnText))
        content.add(card, 12)
        val buttons = mutableListOf<View>()
        if (state.canRetry) buttons += ui.button("Try again", ButtonStyle.PRIMARY) { actions.onRetry() }
        val settingsKinds = setOf(WingmanException.Kind.NO_KEY, WingmanException.Kind.AUTH, WingmanException.Kind.BILLING)
        if (state.kind in settingsKinds) buttons += ui.button("Open Wingman settings", ButtonStyle.SECONDARY) { actions.onOpenSettings() }
        buttons += ui.button("Close", ButtonStyle.OUTLINE) { actions.onClose() }
        content.add(ui.buttonRow(buttons), 16)
    }

    private fun renderReplies(state: PanelState.Replies) {
        val r = state.result
        header.text = if (state.matchName.isNotBlank()) "Wingman · ${state.matchName}" else "Wingman"

        if (r.pageType == "other" && state.replies.isEmpty()) {
            content.add(ui.title("Nothing to reply to here"), 8)
            content.add(ui.text("This doesn't look like a chat or a profile. Open a chat in Bumble, Tinder or Hinge, then tap the bubble again.", 15f, p.muted), 8)
            content.add(ui.buttonRow(listOf(ui.button("Read the screen again", ButtonStyle.PRIMARY) { actions.onRefresh() })), 16)
            footer(state.footer)
            return
        }

        if (r.pageType == "chat" && (r.read.summary.isNotBlank() || r.read.tip.isNotBlank())) {
            val card = ui.card()
            val top = ui.row()
            top.addView(interestPill(r.read.interest))
            if (r.read.vibe.isNotBlank()) {
                top.addView(ui.caption(r.read.vibe).apply { setPadding(ui.dp(10), 0, 0, 0); maxLines = 2 }, ui.weight())
            }
            card.add(top)
            if (r.read.summary.isNotBlank()) card.add(ui.text(r.read.summary, 14f), 10)
            if (r.read.tip.isNotBlank()) card.add(ui.text("Tip: ${r.read.tip}", 14f, p.accent, bold = true), 8)
            content.add(card, 4)
        }

        if (r.caution.isNotBlank()) {
            content.add(ui.card(p.warnBg).apply { add(ui.text(r.caution, 14f, p.warnText)) }, 10)
        }

        content.add(ui.title(if (r.pageType == "profile") "Openers" else "Replies"), 18)
        if (state.request.intent.isNotBlank()) {
            content.add(ui.chip("About: “${state.request.intent}”  ×", selected = true) { actions.onClearIntent() }, 8, ui.wrap())
        }
        if (state.replies.isEmpty()) {
            content.add(ui.text("No suggestions this time. Try another tone, or tap Read the screen again.", 14f, p.muted), 8)
        }
        state.replies.forEachIndexed { i, reply -> content.add(replyCard(i, reply, state.busy), 10) }

        content.add(ui.caption("Tone"), 20)
        content.add(ui.chipRow(Tone.entries.map { tone -> ui.chip(tone.label, tone == state.request.tone) { actions.onTone(tone) } }), 6)
        content.add(
            ui.chipRow(
                listOf(
                    ui.chip("Steer toward a date", state.request.towardDate) { actions.onToggleDate() },
                    ui.chip("Think harder", state.request.thinkHarder) { actions.onToggleThinkHarder() },
                ),
            ),
            8,
        )
        content.add(ui.buttonRow(listOf(ui.button("Say something specific…", ButtonStyle.SECONDARY) { actions.onAskIntent() })), 12)

        val name = state.matchName.ifBlank { "this match" }
        content.add(ui.caption("Their profile"), 20)
        content.add(
            ui.buttonRow(
                listOf(
                    ui.button("Analyze $name's profile", ButtonStyle.OUTLINE) { actions.onAnalyzeProfile() },
                    ui.button(if (state.hasNotes) "Notes about $name" else "Add notes", ButtonStyle.OUTLINE) { actions.onEditNotes() },
                ),
            ),
            6,
        )

        if (r.conversation.isNotEmpty()) content.add(readSection(r, state.matchName), 20)
        footer(state.footer)
    }

    private fun replyCard(index: Int, reply: Reply, busy: Int): View {
        val card = ui.card()
        if (reply.label.isNotBlank()) card.add(ui.text(reply.label.uppercase(), 12f, p.accent, bold = true))
        card.add(ui.text(reply.text, 17f), 4)
        if (reply.why.isNotBlank()) card.add(ui.caption(reply.why), 6)
        if (busy == index) {
            val row = ui.row()
            row.addView(ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(p.accent) }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
            row.addView(ui.caption("Rewriting…").apply { setPadding(ui.dp(8), 0, 0, 0) })
            card.add(row, 12)
            return card
        }
        val enabled = busy < 0
        val buttons = listOf(
            ui.button("Use", ButtonStyle.PRIMARY) { actions.onUse(reply.text) },
            ui.button("Copy", ButtonStyle.SECONDARY) { actions.onCopy(reply.text) },
            ui.button(if (tweakOpen == index) "Hide tweaks" else "Tweak", ButtonStyle.QUIET) {
                tweakOpen = if (tweakOpen == index) -1 else index
                rerender()
            },
        )
        buttons.drop(2).forEach { it.isEnabled = enabled; it.alpha = if (enabled) 1f else 0.4f }
        card.add(ui.buttonRow(buttons), 10)
        if (tweakOpen == index && enabled) {
            card.add(
                ui.chipRow(Tweak.entries.map { t -> ui.chip(t.label) { tweakOpen = -1; actions.onTweak(index, t) } }),
                8,
            )
        }
        return card
    }

    private fun readSection(r: Suggestions, matchName: String): View {
        val box = ui.vertical()
        val toggle = ui.text(if (readOpen) "Hide what Wingman read" else "What Wingman read", 14f, p.accent, bold = true).apply {
            setPadding(0, ui.dp(8), 0, ui.dp(8))
            isClickable = true
            setOnClickListener { readOpen = !readOpen; rerender() }
        }
        box.add(toggle)
        if (readOpen) {
            val card = ui.card()
            val them = matchName.ifBlank { "Them" }
            r.conversation.forEach { line ->
                card.add(ui.text("${if (line.fromMe) "You" else them}: ${line.text}", 14f, if (line.fromMe) p.text else p.muted), 4)
            }
            card.add(ui.caption("Mixed up who said what? Scroll so the latest messages are on screen and tap ↻ at the top."), 10)
            box.add(card, 4)
        }
        return box
    }

    private fun interestPill(interest: String): TextView {
        val (label, color) = when (interest) {
            "high" -> "Interest: high" to p.good
            "medium" -> "Interest: medium" to p.accent
            "low" -> "Interest: low" to p.warnText
            else -> "Interest: unclear" to p.muted
        }
        return ui.text(label, 12f, color, bold = true).apply {
            setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4))
            background = ui.shape(p.surface, 12, p.border)
        }
    }

    private fun renderProfile(state: PanelState.Profile) {
        val a = state.analysis
        header.text = if (a.name.isNotBlank()) "Wingman · ${a.name}" else "Wingman · profile"
        val title = listOf(a.name, a.age).filter { it.isNotBlank() }.joinToString(", ").ifBlank { "Their profile" }
        content.add(ui.title(title), 6)
        if (a.vibe.isNotBlank()) content.add(ui.caption(a.vibe), 2)
        if (a.summary.isNotBlank()) content.add(ui.text(a.summary, 15f), 8)
        if (a.interests.isNotEmpty()) content.add(ui.buttonRow(a.interests.map { ui.chip(it) }), 10)

        if (a.hooks.isNotEmpty()) {
            content.add(ui.title("Things to bring up"), 18)
            a.hooks.forEach { hook ->
                val card = ui.card()
                card.add(ui.text(hook.detail, 15f, bold = true))
                if (hook.angle.isNotBlank()) card.add(ui.text(hook.angle, 14f, p.muted), 4)
                content.add(card, 8)
            }
        }
        if (a.commonGround.isNotEmpty()) {
            content.add(ui.title("In common"), 18)
            a.commonGround.forEach { content.add(ui.text("• $it", 15f), 4) }
        }
        if (a.avoid.isNotEmpty()) {
            content.add(ui.title("Probably skip"), 18)
            a.avoid.forEach { content.add(ui.text("• $it", 15f, p.muted), 4) }
        }
        if (a.openers.isNotEmpty()) {
            content.add(ui.title("Openers"), 18)
            a.openers.forEach { opener ->
                val card = ui.card()
                card.add(ui.text(opener.text, 17f))
                if (opener.why.isNotBlank()) card.add(ui.caption(opener.why), 6)
                card.add(
                    ui.buttonRow(
                        listOf(
                            ui.button("Use", ButtonStyle.PRIMARY) { actions.onUse(opener.text) },
                            ui.button("Copy", ButtonStyle.SECONDARY) { actions.onCopy(opener.text) },
                        ),
                    ),
                    10,
                )
                content.add(card, 10)
            }
        }
        if (state.notes.isNotBlank()) {
            content.add(ui.caption("Your notes"), 18)
            content.add(ui.text(state.notes, 14f), 4)
        }
        val buttons = mutableListOf<View>(ui.button(if (state.notes.isBlank()) "Add notes" else "Edit notes", ButtonStyle.OUTLINE) { actions.onEditNotes() })
        if (state.canGoBack) buttons += ui.button("Back to replies", ButtonStyle.SECONDARY) { actions.onBack() }
        content.add(ui.buttonRow(buttons), 18)
        content.add(ui.caption("Saved for later: Wingman uses this when it writes replies to ${a.name.ifBlank { "this match" }}."), 10)
        footer(state.footer)
    }

    private fun renderMenu(state: PanelState.Menu) {
        header.text = "Wingman"
        val items = listOf(
            "Reply ideas for this screen" to { actions.onRefresh() },
            "Analyze their profile" to { actions.onAnalyzeProfile() },
            "Learn my texting style from this chat" to { actions.onLearn(LearnMode.STYLE) },
            "Read my own profile" to { actions.onLearn(LearnMode.PROFILE) },
            "Hide the bubble until I leave this app" to { actions.onHideBubble() },
            "Wingman settings" to { actions.onOpenSettings() },
        )
        items.forEach { (label, action) ->
            content.add(ui.button(label, ButtonStyle.OUTLINE) { action() }.apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START }, 8)
        }
        if (state.canGoBack) content.add(ui.button("Back", ButtonStyle.QUIET) { actions.onBack() }, 8, ui.wrap())
        content.add(ui.caption("Wingman never sends anything. Use puts a reply in the message box; you press Send."), 16)
    }

    private fun renderDone(state: PanelState.Done) {
        header.text = "Wingman"
        content.add(ui.title(state.title), 8)
        content.add(ui.text(state.body, 15f), 8)
        content.add(ui.buttonRow(listOf(ui.button("Done", ButtonStyle.PRIMARY) { actions.onClose() })), 18)
    }

    private fun footer(text: String) {
        if (text.isNotBlank()) content.add(ui.caption(text).apply { gravity = Gravity.CENTER }, 20)
    }
}

enum class CaptureMode { HER_PROFILE, MY_PROFILE, MY_CHAT }

interface BarActions {
    fun onBarAdd()
    fun onBarDone()
    fun onBarCancel()
}

/** A small bar at the top of the screen while you scroll through a profile and add its parts. */
class CaptureBar(context: Context, private val actions: BarActions) : FrameLayout(context) {
    private val ui = Ui(context)
    private val p = ui.p
    private val card = ui.vertical(14).apply {
        background = ui.shape(p.surface, 18, p.border)
        elevation = ui.dp(6).toFloat()
    }

    init {
        setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(12))
        clipToPadding = false
        addView(card)
    }

    fun render(mode: CaptureMode, count: Int, max: Int) {
        card.removeAllViews()
        val (title, hint) = when (mode) {
            CaptureMode.HER_PROFILE -> (if (count == 0) "Their profile" else "Their profile: $count of $max parts added") to
                (if (count == 0) "Open their profile, then tap Add. Scroll to see more and add again." else "Scroll to the next part and tap Add, or Analyze now.")
            CaptureMode.MY_PROFILE -> "Your profile" to "Open your own profile in the app, then tap Read it."
            CaptureMode.MY_CHAT -> "Your texting style" to "Open a chat where you've sent a few messages, then tap Read it."
        }
        card.add(ui.text(title, 15f, bold = true))
        card.add(ui.caption(hint), 2)
        val buttons = mutableListOf<View>()
        when (mode) {
            CaptureMode.HER_PROFILE -> {
                buttons += ui.button(if (count == 0) "Add this screen" else "Add this part", ButtonStyle.PRIMARY) { actions.onBarAdd() }
                if (count > 0) buttons += ui.button("Analyze", ButtonStyle.SECONDARY) { actions.onBarDone() }
            }
            else -> buttons += ui.button("Read it", ButtonStyle.PRIMARY) { actions.onBarAdd() }
        }
        buttons += ui.button("Cancel", ButtonStyle.QUIET) { actions.onBarCancel() }
        card.add(ui.buttonRow(buttons), 10)
    }
}
