package app.wingman

import android.app.Dialog
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import app.wingman.core.LearnMode
import app.wingman.core.WingmanException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/**
 * Runs the real screens on the JVM (no phone needed): the settings screen, the demo panel through
 * every state, the text box, and the accessibility service against a fake Bumble window.
 * Each screen is also measured, laid out and drawn, to catch crashes in layout and drawing code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-xhdpi")
class SmokeTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() {
        Store(app).clearAll()
    }

    // ---- Settings screen ----

    @Test
    fun `settings screen saves the key, your profile and settings`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.window.decorView
        assertTrue(hasText(root, "No key yet"))
        assertTrue("accessibility is off in a fresh install", hasText(root, "Off"))
        snapScroll(root, "settings_light")

        field(root, "Paste your key").setText("AIzaSyTestKey1234abcd")
        click(button(root, "Save key"))
        assertEquals("AIzaSyTestKey1234abcd", Store(activity).apiKey)
        assertTrue(hasText(root, "Key saved (ends in abcd)"))

        field(root, "e.g. 27").setText("29, architect in Mumbai")
        field(root, "e.g. short and teasing").setText("dry humour, lowercase")
        controller.pause()
        assertEquals("29, architect in Mumbai", Store(activity).me.about)
        assertEquals("dry humour, lowercase", Store(activity).me.style)
        controller.resume()

        click(all(root).filterIsInstance<TextView>().first { it.text.toString().startsWith("Gemini 3.5 Flash Lite") })
        assertEquals("gemini-3.5-flash-lite", Store(activity).model.id)
        click(button(root, "5"))
        assertEquals(5, Store(activity).replyCount)
        click(all(root).filterIsInstance<TextView>().first { it.text.toString() == "Show the bubble in dating apps" })
        assertFalse(Store(activity).bubbleEnabled)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `settings screen in dark mode`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        snapScroll(activity.window.decorView, "settings_dark")
    }

    // ---- Demo: the real panel with sample answers ----

    @Test
    fun `demo panel goes through replies, tweaks, tone, profile, menu and learning`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        click(button(activity.window.decorView, "Try the demo"))
        val dialog = ShadowDialog.getLatestDialog() as Dialog
        val panel = { dialog.window!!.decorView }
        assertTrue(dialog.isShowing)

        waitFor { hasText(panel(), "Use") }
        assertTrue(hasText(panel(), "Ananya"))
        assertEquals(4, all(panel()).count { it is TextView && it.text.toString() == "Use" })
        snap(panel(), "demo_replies")

        // Copy, then Use (in the demo, Use copies and explains).
        click(buttons(panel(), "Copy").first())
        assertNotNull(clipboard())
        click(buttons(panel(), "Tweak").first())
        assertTrue(hasText(panel(), "Shorter"))
        snap(panel(), "demo_tweaks")
        click(button(panel(), "Shorter"))
        assertTrue(hasText(panel(), "Rewriting"))
        waitFor { !hasText(panel(), "Rewriting") }
        assertTrue("tweaked reply ends with the demo emoji", hasText(panel(), "😄"))

        click(button(panel(), "Playful"))
        waitFor { hasText(panel(), "Use") }

        click(button(panel(), "Analyze Ananya's profile"))
        waitFor { hasText(panel(), "Back to replies") }
        snap(panel(), "demo_profile")
        click(button(panel(), "Back to replies"))
        assertTrue(hasText(panel(), "Use"))

        click(all(panel()).first { it.contentDescription == "More options" })
        assertTrue(hasText(panel(), "Learn my texting style from this chat"))
        snap(panel(), "demo_menu")
        click(button(panel(), "Learn my texting style from this chat"))
        waitFor { hasText(panel(), "Updated your profile") }
        assertTrue(hasText(panel(), "Demo: your profile wasn't changed."))
        snap(panel(), "demo_learned")
        assertEquals("", Store(activity).me.style)

        click(button(panel(), "Done"))
        assertFalse(dialog.isShowing)

        // Open again and use a reply: copied, with an explanation.
        click(button(activity.window.decorView, "Try the demo"))
        val again = ShadowDialog.getLatestDialog() as Dialog
        waitFor { hasText(again.window!!.decorView, "Use") }
        click(buttons(again.window!!.decorView, "Use").first())
        assertFalse(again.isShowing)
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("Demo:"))
    }

    @Test
    @Config(qualifiers = "+night")
    fun `demo panel in dark mode`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        click(button(activity.window.decorView, "Try the demo"))
        val dialog = ShadowDialog.getLatestDialog() as Dialog
        waitFor { hasText(dialog.window!!.decorView, "Use") }
        snap(dialog.window!!.decorView, "demo_replies_dark")
    }

    @Test
    fun `panel renders error, loading and done states, and the capture bar`() {
        val actions = RecordingActions()
        val context = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val panel = PanelView(context, actions)
        panel.render(PanelState.Failed("Your Claude API key was rejected. Check it in Wingman's settings.", WingmanException.Kind.AUTH, canRetry = false))
        assertTrue(hasText(panel, "Open Wingman settings"))
        snap(panel, "panel_error")
        click(button(panel, "Open Wingman settings"))
        assertEquals("settings", actions.last)

        panel.render(PanelState.Loading("Reading the chat…"))
        assertTrue(hasText(panel, "Reading the chat"))
        snap(panel, "panel_loading")

        panel.render(PanelState.Failed("Claude is busy right now. Try again in a minute.", WingmanException.Kind.RATE, canRetry = true))
        click(button(panel, "Try again"))
        assertEquals("retry", actions.last)

        val bar = CaptureBar(context, actions)
        bar.render(CaptureMode.HER_PROFILE, 0, 4)
        assertTrue(hasText(bar, "Add this screen"))
        bar.render(CaptureMode.HER_PROFILE, 2, 4)
        assertTrue(hasText(bar, "2 of 4"))
        snap(bar, "capture_bar", height = WRAP)
        click(button(bar, "Analyze"))
        assertEquals("barDone", actions.last)
    }

    // ---- The text box ----

    @Test
    fun `ask box closes with what you typed`() {
        val intent = Intent(app, AskActivity::class.java)
            .putExtra(AskActivity.EXTRA_KIND, AskKind.INTENT.name)
            .putExtra(AskActivity.EXTRA_TITLE, "What do you want to say?")
            .putExtra(AskActivity.EXTRA_TEXT, "")
        val activity = Robolectric.buildActivity(AskActivity::class.java, intent).setup().get()
        val root = activity.window.decorView
        all(root).filterIsInstance<EditText>().single().setText("I'm free Saturday")
        snap(root, "ask_box", height = WRAP)
        click(button(root, "Get replies"))
        assertTrue(activity.isFinishing)
    }

    // ---- The accessibility service, against a fake Bumble window ----

    @Test
    fun `service shows the bubble in Bumble, reads the chat, fills the message box and hides when you leave`() {
        val serviceController = Robolectric.buildService(WingmanService::class.java).create()
        val service = serviceController.get()
        val shadow = shadowOf(service)
        callProtected(service, "onServiceConnected")
        assertEquals(service, WingmanService.instance)

        val messageBox = node("com.bumble.app", null, Rect(40, 1600, 700, 1680), editable = true, cls = "android.widget.EditText")
        shadow.setWindows(listOf(bumbleChat(messageBox)))
        windowsChanged(service)
        assertNotNull("bubble shows in Bumble", get<View?>(service, "bubble"))

        // Tap the bubble: no key yet, so the panel explains that after reading the screen.
        click(get<View>(service, "bubble"))
        waitFor { get<View?>(service, "sheetView")?.let { hasText(it, "API key") } == true }
        assertNull("bubble hides while the panel is open", get<View?>(service, "bubble"))
        val read = get<PanelController>(service, "controller").let { get<app.wingman.core.CapturedScreen?>(it, "screen") }
        assertNotNull("the chat was read", read)
        assertTrue(read!!.text.contains("are you more of a mountains or beaches person"))
        assertFalse("the draft in the message box is never read", read.text.contains("my secret draft"))
        assertEquals("Riya", read.title)

        // Use: fills the message box and nothing else.
        service.useReply("mountains, obviously. you?")
        val actions = shadowOf(messageBox).performedActions
        assertEquals(listOf(AccessibilityNodeInfo.ACTION_SET_TEXT), actions)
        assertEquals("mountains, obviously. you?", shadowOf(messageBox).performedActionsWithArgs.single().second
            .getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE))

        // The text box: the panel goes away while it's open and comes back with the answer.
        service.ask(AskKind.NOTES, "Notes about Riya", "")
        assertNull(get<View?>(service, "sheetView"))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(AskActivity::class.java.name, started.component!!.className)
        service.onAsked(AskKind.NOTES, "loves Goa")
        pump(400)
        assertNotNull("panel is back after the text box", get<View?>(service, "sheetView"))
        assertEquals("loves Goa", Store(app).memory("bumble:riya")?.notes)

        // Close: the bubble comes back.
        get<PanelController>(service, "controller").onClose()
        pump(50)
        assertNotNull(get<View?>(service, "bubble"))

        // Hide from the menu: gone until you leave Bumble.
        get<PanelController>(service, "controller").onLearn(LearnMode.PROFILE)
        assertNotNull("capture bar for reading your own profile", get<View?>(service, "barView"))
        get<PanelController>(service, "controller").onBarCancel()
        get<PanelController>(service, "controller").onHideBubble()
        pump(50)
        assertNull(get<View?>(service, "bubble"))

        // Leave for the home screen: no bubble; come back: bubble again.
        shadow.setWindows(listOf(window("com.android.launcher3", node("com.android.launcher3", "Phone", Rect(0, 0, 200, 200)))))
        windowsChanged(service)
        assertNull(get<View?>(service, "bubble"))
        shadow.setWindows(listOf(bumbleChat(messageBox)))
        windowsChanged(service)
        assertNotNull(get<View?>(service, "bubble"))

        serviceController.destroy()
        assertNull(WingmanService.instance)
    }

    // ---- Fake screens ----

    private fun bumbleChat(messageBox: AccessibilityNodeInfo): AccessibilityWindowInfo {
        val pkg = "com.bumble.app"
        val list = node(pkg, null, Rect(0, 200, 786, 1580), scrollable = true, cls = "androidx.recyclerview.widget.RecyclerView").also { list ->
            add(list, node(pkg, "hey! loved your trek photos", Rect(400, 300, 760, 380)))
            add(list, node(pkg, "haha thanks, that was Triund", Rect(30, 420, 420, 500)))
            add(list, node(pkg, "are you more of a mountains or beaches person", Rect(30, 540, 520, 640)))
        }
        messageBox.text = "my secret draft"
        val root = node(pkg, null, Rect(0, 0, 786, 1704), cls = "android.widget.FrameLayout").also { root ->
            add(root, node(pkg, "Riya", Rect(120, 80, 300, 140)))
            add(root, list)
            add(root, messageBox)
        }
        return window(pkg, root)
    }

    private fun window(pkg: String, root: AccessibilityNodeInfo): AccessibilityWindowInfo =
        AccessibilityWindowInfo.obtain().also { w ->
            shadowOf(w).setType(AccessibilityWindowInfo.TYPE_APPLICATION)
            shadowOf(w).setRoot(root)
            shadowOf(w).setLayer(1)
            shadowOf(w).setFocused(true)
            shadowOf(w).setActive(true)
            assertEquals(pkg, root.packageName)
        }

    private fun node(
        pkg: String,
        text: String?,
        bounds: Rect,
        editable: Boolean = false,
        scrollable: Boolean = false,
        cls: String = "android.widget.TextView",
    ): AccessibilityNodeInfo = AccessibilityNodeInfo.obtain().apply {
        packageName = pkg
        className = cls
        this.text = text
        setBoundsInScreen(bounds)
        isVisibleToUser = true
        isEditable = editable
        isScrollable = scrollable
    }

    private fun add(parent: AccessibilityNodeInfo, child: AccessibilityNodeInfo) = shadowOf(parent).addChild(child)

    private fun windowsChanged(service: WingmanService) {
        service.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOWS_CHANGED))
        pump(400)
    }

    // ---- Helpers ----

    private class RecordingActions : PanelActions, BarActions {
        var last = ""
        override fun onClose() { last = "close" }
        override fun onRefresh() { last = "refresh" }
        override fun onRetry() { last = "retry" }
        override fun onUse(text: String) { last = "use" }
        override fun onCopy(text: String) { last = "copy" }
        override fun onTweak(index: Int, tweak: app.wingman.core.Tweak) { last = "tweak" }
        override fun onTone(tone: app.wingman.core.Tone) { last = "tone" }
        override fun onToggleDate() { last = "date" }
        override fun onToggleThinkHarder() { last = "harder" }
        override fun onAskIntent() { last = "ask" }
        override fun onClearIntent() { last = "clear" }
        override fun onAnalyzeProfile() { last = "analyze" }
        override fun onEditNotes() { last = "notes" }
        override fun onMenu() { last = "menu" }
        override fun onBack() { last = "back" }
        override fun onLearn(mode: LearnMode) { last = "learn" }
        override fun onHideBubble() { last = "hide" }
        override fun onOpenSettings() { last = "settings" }
        override fun onBarAdd() { last = "barAdd" }
        override fun onBarDone() { last = "barDone" }
        override fun onBarCancel() { last = "barCancel" }
    }

    private fun pump(ms: Long = 16) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Background work runs on real threads; let it finish and deliver its result on the main thread. */
    private fun waitFor(timeoutMs: Long = 8000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            pump(50)
            if (condition()) return
            Thread.sleep(50)
        }
        throw AssertionError("timed out waiting for the panel")
    }

    private fun all(root: View): List<View> = buildList {
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
    }

    private fun hasText(root: View, fragment: String) = all(root).any { it is TextView && it.text.toString().contains(fragment) }

    private fun buttons(root: View, label: String) = all(root).filter { it is TextView && it.text.toString() == label }

    private fun button(root: View, label: String): View =
        buttons(root, label).firstOrNull() ?: throw AssertionError("no \"$label\" on screen; texts: " +
            all(root).filterIsInstance<TextView>().joinToString(" | ") { it.text.toString().take(40) })

    private fun field(root: View, hintStart: String): EditText =
        all(root).filterIsInstance<EditText>().first { it.hint?.toString()?.startsWith(hintStart) == true }

    private fun click(view: View) {
        // Radio buttons and switches return false here (no click listener) but still toggle.
        assertTrue("not clickable: $view", view.isClickable)
        view.performClick()
        pump()
    }

    private fun clipboard(): CharSequence? = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text

    @Suppress("UNCHECKED_CAST")
    private fun <T> get(target: Any, name: String): T {
        val field = generateSequence<Class<*>>(target.javaClass) { it.superclass }.firstNotNullOf { c ->
            c.declaredFields.firstOrNull { it.name == name }
        }
        field.isAccessible = true
        return field.get(target) as T
    }

    private fun callProtected(target: Any, name: String) {
        target.javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(target)
    }

    // ---- Layout and drawing ----

    private val screenW get() = app.resources.displayMetrics.widthPixels
    private val screenH get() = app.resources.displayMetrics.heightPixels
    private val WRAP = -1

    private fun snap(view: View, name: String, height: Int = screenH) {
        val h = if (height == WRAP) {
            view.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            view.measuredHeight
        } else {
            height
        }
        view.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, screenW, h)
        pump(400) // let the slide-in animation finish
        draw(view, screenW, h, name)
    }

    /** The whole settings page, not just the part that fits on screen. */
    private fun snapScroll(root: View, name: String) {
        val scroll = all(root).filterIsInstance<ScrollView>().first()
        val content = scroll.getChildAt(0)
        content.measure(View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        content.layout(0, 0, content.measuredWidth, content.measuredHeight)
        assertTrue("$name: settings page has content", content.measuredHeight > screenH)
        draw(content, content.measuredWidth, content.measuredHeight, name)
    }

    private fun draw(view: View, w: Int, h: Int, name: String) {
        assertTrue("$name: laid out", w > 0 && h > 0)
        view.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))
    }
}
