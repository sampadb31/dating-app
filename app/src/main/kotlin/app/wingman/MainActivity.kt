package app.wingman

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.wingman.core.CapturedScreen
import app.wingman.core.ClaudeModel
import app.wingman.core.DatingApp
import app.wingman.core.UserProfile

/** Setup and settings: API key, turning on the bubble, your profile, model, spending and privacy. */
class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var ui: Ui
    private val p get() = ui.p
    private var loading = false
    private var demo: Dialog? = null

    private lateinit var keyStatus: TextView
    private lateinit var keyInput: EditText
    private lateinit var removeKey: View
    private lateinit var serviceStatus: TextView
    private lateinit var serviceButton: TextView
    private lateinit var aboutInput: EditText
    private lateinit var styleInput: EditText
    private lateinit var examplesInput: EditText
    private lateinit var modelGroup: RadioGroup
    private lateinit var countRow: LinearLayout
    private lateinit var bubbleSwitch: Switch
    private lateinit var spendText: TextView
    private lateinit var matchesText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        ui = Ui(this)

        val content = ui.vertical(20)
        buildHeader(content)
        buildKey(content)
        buildService(content)
        buildAboutMe(content)
        buildHowTo(content)
        buildSettings(content)
        buildSpending(content)
        buildPrivacy(content)
        content.add(ui.caption("Wingman 1.0 · suggestions only. You decide what to send."), 20)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        // The frame takes the system-bar and keyboard insets, so the scroll view shrinks like it would with adjustResize.
        val root = FrameLayout(this).apply {
            setBackgroundColor(p.bg)
            addView(scroll)
            padForSystemBars()
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        super.onPause()
        saveAboutMe()
    }

    override fun onDestroy() {
        demo?.dismiss()
        super.onDestroy()
    }

    // ---- Sections ----

    private fun section(content: LinearLayout, title: String, subtitle: String? = null): LinearLayout {
        val card = ui.vertical(16).apply { background = ui.shape(p.surface, 18, p.border) }
        card.add(ui.title(title))
        if (subtitle != null) card.add(ui.caption(subtitle), 4)
        content.add(card, 16)
        return card
    }

    private fun label(text: String) = ui.text(text, 13f, p.muted, bold = true)

    private fun buildHeader(content: LinearLayout) {
        val row = ui.row()
        row.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }, LinearLayout.LayoutParams(ui.dp(52), ui.dp(52)))
        val texts = ui.vertical().apply { setPadding(ui.dp(12), 0, 0, 0) }
        texts.add(ui.text("Wingman", 26f, bold = true))
        texts.add(ui.caption("Reply ideas for Bumble, Tinder and Hinge, from Claude. You always press Send."), 2)
        row.addView(texts, ui.weight())
        content.add(row, 8)
    }

    private fun buildKey(content: LinearLayout) {
        val card = section(
            content,
            "1. Your Claude API key",
            "Wingman uses your own key, so you pay Claude directly for what you use: a few cents a tap. The key stays on this phone.",
        )
        keyStatus = ui.text("", 14f, bold = true)
        card.add(keyStatus, 12)
        keyInput = ui.field("Paste your key (starts with sk-ant-)").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = Typeface.MONOSPACE
        }
        card.add(keyInput, 10)
        removeKey = ui.button("Remove", ButtonStyle.QUIET) {
            confirm("Remove your API key?", "Wingman can't suggest replies until you add a key again.") {
                store.apiKey = ""
                refresh()
            }
        }
        card.add(
            ui.buttonRow(
                listOf(
                    ui.button("Save key", ButtonStyle.PRIMARY) { saveKey() },
                    ui.button("Paste", ButtonStyle.SECONDARY) { pasteKey() },
                    ui.button("Get a key", ButtonStyle.OUTLINE) { openLink("https://platform.claude.com/settings/keys") },
                    removeKey,
                ),
            ),
            10,
        )
        card.add(ui.caption("No key yet? Sign in at platform.claude.com, add some credit under Billing (5 dollars lasts a long time), then create a key under API keys and copy it."), 10)
    }

    private fun buildService(content: LinearLayout) {
        val card = section(
            content,
            "2. Turn on the bubble",
            "Android calls this an Accessibility permission. It lets Wingman see which app is open, and read the screen when you tap the bubble.",
        )
        serviceStatus = ui.text("", 14f, bold = true)
        card.add(serviceStatus, 12)
        serviceButton = ui.button("Open Accessibility settings", ButtonStyle.PRIMARY) { openSettingsScreen(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        card.add(ui.buttonRow(listOf(serviceButton)), 10)
        card.add(ui.caption("In Accessibility, find Wingman (often under Downloaded apps or Installed apps), turn it on and tap Allow."), 10)
        if (Build.VERSION.SDK_INT >= 33) {
            val help = ui.card(p.warnBg)
            help.add(ui.text("Greyed out, or it says \"Restricted setting\"?", 14f, p.warnText, bold = true))
            help.add(
                ui.text(
                    "Android 13 and later block this for apps installed from a file until you allow it:\n" +
                        "1. Try to turn on Wingman once, and close the message.\n" +
                        "2. Tap Open App info below, then ⋮ at the top right, then Allow restricted settings. Confirm.\n" +
                        "3. Go back to Accessibility and turn on Wingman.",
                    13f,
                    p.warnText,
                ),
                4,
            )
            help.add(ui.buttonRow(listOf(ui.button("Open App info", ButtonStyle.OUTLINE) { openAppInfo() })), 10)
            card.add(help, 12)
        }
        card.add(ui.caption("On Xiaomi, Oppo, Vivo, Realme and some Samsung phones, also set Wingman's battery use to Unrestricted (App info, then Battery), or the phone may switch the bubble off."), 10)
    }

    private fun buildAboutMe(content: LinearLayout) {
        val card = section(
            content,
            "3. About you (optional)",
            "Real details make better replies. Wingman never makes things up about you, so the more it knows, the more it can use.",
        )
        card.add(label("About you"), 12)
        aboutInput = ui.field("e.g. 27, product designer in Pune. Into treks, filter coffee and stand-up comedy", multiline = true)
        card.add(aboutInput, 4)
        card.add(label("How you text"), 12)
        styleInput = ui.field("e.g. short and teasing, mostly lowercase, some Hinglish, few emojis", multiline = true)
        card.add(styleInput, 4)
        card.add(label("Messages you've sent (one per line)"), 12)
        examplesInput = ui.field("A few of your own messages, so replies sound like you", multiline = true)
        card.add(examplesInput, 4)
        card.add(ui.caption("Saved on this phone as you type. Or let Wingman fill these in: in the dating app, hold the bubble and choose Read my own profile or Learn my texting style."), 10)
    }

    private fun buildHowTo(content: LinearLayout) {
        val card = section(content, "How to use it")
        val steps = listOf(
            "Open a chat or a profile in Bumble, Tinder or Hinge.",
            "Tap the purple Wingman bubble. It reads the screen and suggests replies in a few seconds.",
            "Tap Use to put a reply in the message box, change it if you like, and press Send yourself. Or tap Copy.",
            "Not quite right? Pick a tone, tap Tweak for shorter or funnier, or tap Say something specific.",
            "Hold the bubble for more: analyze a whole profile, learn your texting style, or hide the bubble. Drag the bubble to move it.",
        )
        steps.forEachIndexed { i, step -> card.add(ui.text("${i + 1}. $step", 14f), if (i == 0) 10 else 6) }
        card.add(ui.buttonRow(listOf(ui.button("Try the demo", ButtonStyle.SECONDARY) { openDemo() })), 12)
        card.add(ui.caption("The demo shows a sample chat. It needs no key and sends nothing."), 6)
    }

    private fun buildSettings(content: LinearLayout) {
        val card = section(content, "Settings")
        card.add(label("Claude model"), 12)
        val estimates = mapOf(
            ClaudeModel.OPUS_5_5 to "about 3 to 6 cents a tap",
            ClaudeModel.SONNET_5_5 to "about 2 to 3 cents a tap",
            ClaudeModel.HAIKU_5_5 to "well under 1 cent a tap",
        )
        modelGroup = RadioGroup(this)
        for (model in ClaudeModel.entries) {
            val text = SpannableStringBuilder(model.label).append("\n")
            val start = text.length
            text.append(estimates[model].orEmpty())
            text.setSpan(ForegroundColorSpan(p.muted), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(0.88f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            modelGroup.addView(
                RadioButton(this).apply {
                    id = View.generateViewId()
                    tag = model
                    this.text = text
                    setTextColor(p.text)
                    textSize = 15f
                    buttonTintList = ColorStateList.valueOf(p.accent)
                    setPadding(ui.dp(8), ui.dp(8), 0, ui.dp(8))
                },
            )
        }
        modelGroup.setOnCheckedChangeListener { group, checkedId ->
            val model = group.findViewById<RadioButton>(checkedId)?.tag as? ClaudeModel
            if (!loading && model != null) store.model = model
        }
        card.add(modelGroup, 4)
        card.add(ui.caption("Each reply panel shows what that tap cost."), 2)

        card.add(label("Replies per tap"), 16)
        countRow = ui.row()
        card.add(countRow, 6)

        bubbleSwitch = Switch(this).apply {
            text = "Show the bubble in dating apps"
            setTextColor(p.text)
            textSize = 15f
            setOnCheckedChangeListener { _, on ->
                if (!loading) {
                    store.bubbleEnabled = on
                    WingmanService.instance?.refreshBubble()
                }
            }
        }
        card.add(bubbleSwitch, 16)
    }

    private fun renderCount() {
        countRow.removeAllViews()
        val current = store.replyCount
        for (n in 3..5) {
            countRow.addView(
                ui.chip("$n", n == current) {
                    store.replyCount = n
                    renderCount()
                },
                ui.wrap().apply { if (n > 3) marginStart = ui.dp(8) },
            )
        }
    }

    private fun buildSpending(content: LinearLayout) {
        val card = section(content, "Spending")
        spendText = ui.text("", 15f)
        card.add(spendText, 8)
        card.add(ui.caption("Estimated from Claude's token counts. Claude bills your API account directly; you can set a monthly limit at platform.claude.com."), 6)
        card.add(
            ui.buttonRow(
                listOf(
                    ui.button("Reset", ButtonStyle.OUTLINE) {
                        store.resetSpend()
                        refresh()
                    },
                ),
            ),
            10,
        )
    }

    private fun buildPrivacy(content: LinearLayout) {
        val card = section(content, "Privacy")
        val points = listOf(
            "Wingman reads the screen only when you tap the bubble or one of its buttons, and only in Bumble, Tinder and Hinge.",
            "What it reads (a screenshot and the text on screen) goes straight from your phone to Claude with your key. There's no Wingman server.",
            "It never reads what you're typing in the message box.",
            "Your key, your profile and notes about matches stay on this phone and aren't backed up.",
            "Wingman never taps, scrolls or sends messages. Use fills in the message box; you press Send.",
        )
        points.forEachIndexed { i, point -> card.add(ui.text("• $point", 14f), if (i == 0) 8 else 4) }
        matchesText = ui.caption("")
        card.add(matchesText, 12)
        card.add(
            ui.buttonRow(
                listOf(
                    ui.button("Forget notes about matches", ButtonStyle.OUTLINE) {
                        confirm("Forget all matches?", "Deletes the profile summaries and notes Wingman saved about your matches.") {
                            store.clearMatches()
                            refresh()
                        }
                    },
                    ui.button("Reset everything", ButtonStyle.QUIET) {
                        confirm("Reset Wingman?", "Deletes your API key, your profile, notes about matches and all settings from this phone.") {
                            store.clearAll()
                            refresh()
                            toast("Wingman was reset")
                        }
                    },
                ),
            ),
            8,
        )
    }

    // ---- State ----

    private fun refresh() {
        loading = true

        val key = store.apiKey
        if (key.isBlank()) {
            keyStatus.text = "No key yet"
            keyStatus.setTextColor(p.error)
            removeKey.visibility = View.GONE
        } else {
            keyStatus.text = "✓ Key saved (ends in ${key.takeLast(4)})"
            keyStatus.setTextColor(p.good)
            removeKey.visibility = View.VISIBLE
        }

        val enabled = WingmanService.isEnabled(this)
        val running = WingmanService.instance != null
        serviceStatus.text = when {
            enabled && running -> "✓ On. Open Bumble, Tinder or Hinge to see the bubble."
            enabled -> "Turned on, but not running. Turn Wingman off and on again in Accessibility settings."
            else -> "Off"
        }
        serviceStatus.setTextColor(if (enabled && running) p.good else p.error)
        serviceButton.text = if (enabled && running) "Accessibility settings" else "Turn on in Accessibility settings"

        val me = store.me
        aboutInput.setTextIfChanged(me.about)
        styleInput.setTextIfChanged(me.style)
        examplesInput.setTextIfChanged(me.examples)

        val model = store.model
        for (i in 0 until modelGroup.childCount) {
            val button = modelGroup.getChildAt(i) as RadioButton
            if (button.tag == model) modelGroup.check(button.id)
        }
        renderCount()
        bubbleSwitch.isChecked = store.bubbleEnabled

        val reads = store.reads
        spendText.text = if (reads == 0) "Nothing spent yet." else "${formatCost(store.spend)} so far, over $reads ${if (reads == 1) "request" else "requests"}."
        matchesText.text = when (val n = store.matchCount) {
            0 -> "No saved notes about matches."
            1 -> "Wingman has notes about 1 match."
            else -> "Wingman has notes about $n matches."
        }
        loading = false
    }

    private fun EditText.setTextIfChanged(value: String) {
        if (text.toString() != value) setText(value)
    }

    private fun saveAboutMe() {
        if (!::aboutInput.isInitialized) return
        val updated = UserProfile(
            about = aboutInput.text.toString().trim(),
            style = styleInput.text.toString().trim(),
            examples = examplesInput.text.toString().trim(),
        )
        if (updated != store.me) store.me = updated
    }

    // ---- Actions ----

    private fun saveKey() {
        val key = keyInput.text.toString().replace(Regex("\\s+"), "")
        if (key.isEmpty()) {
            toast("Paste your key first.")
            return
        }
        store.apiKey = key
        keyInput.setText("")
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(keyInput.windowToken, 0)
        toast(if (key.startsWith("sk-ant-")) "Key saved" else "Saved, but that doesn't look like a Claude API key (they start with sk-ant-). Double-check it.")
        refresh()
    }

    private fun pasteKey() {
        val clip = getSystemService(ClipboardManager::class.java)?.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) toast("Nothing to paste. Copy your key first.") else keyInput.setText(text)
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: RuntimeException) {
            toast("Open $url in your browser.")
        }
    }

    private fun openSettingsScreen(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: RuntimeException) {
            toast("Open your phone's Settings app, then Accessibility.")
        }
    }

    private fun openAppInfo() {
        openSettingsScreen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun confirm(title: String, message: String, action: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> action() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, if (message.length > 60) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    private fun setClip(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Wingman reply", text))
    }

    // ---- Demo: the real panel with sample answers, in a dialog over this screen ----

    private fun openDemo() {
        if (demo?.isShowing == true) return
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        demo = dialog
        val device = DemoDevice(dialog)
        val controller = PanelController(this, store, DemoBackend(), device)
        device.controller = controller
        dialog.setOnCancelListener { controller.onClose() }
        controller.onBubbleTap()
    }

    private inner class DemoDevice(private val dialog: Dialog) : Device {
        lateinit var controller: PanelController
        private var shown: View? = null

        override val canCapture = false

        override fun capture(onShot: () -> Unit, done: (CapturedScreen?) -> Unit) {
            onShot()
            done(CapturedScreen(DatingApp.BUMBLE, 1080, 2400, "(demo chat)", null, "Ananya"))
        }

        override fun useReply(text: String) {
            setClip(text)
            toast("Demo: in the dating app, Use puts this straight into the message box. It's copied for now.")
        }

        override fun copy(text: String) {
            setClip(text)
            if (Build.VERSION.SDK_INT < 33) toast("Copied")
        }

        override fun ask(kind: AskKind, title: String, initial: String) {
            val input = ui.field(kind.hint, kind.multiline).apply {
                setText(initial)
                setSelection(text.length)
            }
            val box = FrameLayout(this@MainActivity).apply {
                setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
                addView(input)
            }
            val asked = AlertDialog.Builder(this@MainActivity)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(kind.action) { _, _ ->
                    val text = input.text.toString().trim()
                    controller.onAsked(kind, if (kind == AskKind.INTENT && text.isEmpty()) null else text)
                }
                .setNegativeButton("Cancel") { _, _ -> controller.onAsked(kind, null) }
                .setOnCancelListener { controller.onAsked(kind, null) }
                .show()
            asked.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            input.requestFocus()
        }

        override fun showSheet(panel: PanelView) {
            if (shown !== panel) {
                panel.padForSystemBars()
                dialog.setContentView(panel)
                shown = panel
            }
            if (!dialog.isShowing && !isFinishing) dialog.show()
        }

        override fun hideSheet() {
            if (dialog.isShowing) dialog.dismiss()
        }

        override fun showBar(bar: CaptureBar) = Unit

        override fun hideBar() = Unit

        override fun toast(message: String) = this@MainActivity.toast(message)

        override fun openSettings() = hideSheet()

        override fun snoozeBubble() = toast("Demo: in the dating app, this hides the bubble until you next open the app.")
    }
}
