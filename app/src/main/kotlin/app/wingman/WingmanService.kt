package app.wingman

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import app.wingman.core.CapturedScreen
import app.wingman.core.DatingApp
import app.wingman.core.ScreenReader
import app.wingman.core.pickMessageBox
import kotlin.math.roundToInt

/**
 * Shows the bubble while Bumble, Tinder or Hinge is open, reads the screen when you tap it, and fills
 * in the message box when you tap Use. It never taps, scrolls or sends anything in the dating app.
 */
class WingmanService : AccessibilityService(), Device, BubbleView.Listener {
    companion object {
        private const val BUBBLE_DP = 60
        /** Time for Wingman's own windows to disappear from the screen before the screenshot. */
        private const val SHOT_DELAY_MS = 220L
        /** If Android hasn't returned the screenshot by then, carry on with the screen text alone. */
        private const val SHOT_TIMEOUT_MS = 4000L

        /** The running service, so the settings screen and the text box can reach it. */
        @SuppressLint("StaticFieldLeak")
        @Volatile
        var instance: WingmanService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ComponentName(context, WingmanService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var connected = false
    private lateinit var ui: Context
    private lateinit var wm: WindowManager
    private lateinit var store: Store
    private lateinit var controller: PanelController

    /** The dating app in front, or null. */
    private var currentApp: DatingApp? = null
    /** Hidden from the menu: stays hidden until you leave this app. */
    private var snoozed: DatingApp? = null
    private var screenOn = true
    private var unknownStreak = 0
    private var askOpen = false
    private var pendingAnswer: Pair<AskKind, String?>? = null
    private var capturing = false
    private var hiddenForShot = false
    private var lastConfig: Triple<Int, Int, Int>? = null

    private var bubble: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var dragStartX = 0
    private var dragStartY = 0
    private var dragArea = 0 to 0
    private var snap: ValueAnimator? = null
    private var sheetView: View? = null
    private var barView: View? = null

    private val check = Runnable { checkForeground() }
    private val bubbleUpdate = Runnable { updateBubble() }
    private val answerFallback = Runnable { applyAnswer(currentApp) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    if (controller.isOpen) controller.onClose()
                    currentApp = null
                    scheduleBubbleUpdate()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenOn = true
                    scheduleCheck()
                }
            }
        }
    }

    // ---- Lifecycle ----

    override fun onServiceConnected() {
        super.onServiceConnected()
        ui = ContextThemeWrapper(this, R.style.Theme_Wingman)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        store = Store(this)
        controller = PanelController(ui, store, GeminiBackend(store), this)
        lastConfig = configKey(resources.configuration)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screenReceiver, filter)
        connected = true
        instance = this
        scheduleCheck(0)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOWS_CHANGED -> scheduleCheck()
        }
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val key = configKey(newConfig)
        if (!connected || key == lastConfig) return
        lastConfig = key
        // Turned sideways or a different screen size (foldables): the panel was sized for the old screen.
        if (controller.isOpen) controller.onClose()
        removeBubble()
        scheduleBubbleUpdate()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        super.onDestroy()
    }

    private fun shutDown() {
        if (!connected) return
        connected = false
        instance = null
        main.removeCallbacksAndMessages(null)
        snap?.cancel()
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: IllegalArgumentException) {
            // Already unregistered.
        }
        removeBubble()
        removeSheetWindow()
        removeBarWindow()
    }

    private fun configKey(c: Configuration) = Triple(c.orientation, c.screenWidthDp, c.screenHeightDp)

    // ---- Which app is open ----

    private fun scheduleCheck(delayMs: Long = 250) {
        main.removeCallbacks(check)
        main.postDelayed(check, delayMs)
    }

    private fun checkForeground() {
        if (!connected) return
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val pkg = if (!screenOn || locked) {
            ""
        } else {
            val found = foregroundPackage()
            if (found == null && unknownStreak < 3) {
                // The window is still opening; look again shortly.
                unknownStreak++
                scheduleCheck(400)
                return
            }
            found.orEmpty()
        }
        unknownStreak = 0
        // Wingman's own text box is open (or still closing) over the dating app: nothing changed underneath.
        // If no window event follows, answerFallback applies the answer.
        if (pkg == packageName && askOpen) return

        val app = DatingApp.fromPackage(pkg)
        val previous = currentApp
        currentApp = app
        if (snoozed != null && snoozed != app) snoozed = null

        if (pendingAnswer != null) {
            applyAnswer(if (app != null && app == previous) app else null)
        } else if (askOpen && app != previous) {
            // You left the text box for another app without answering: it will cancel itself.
            askOpen = false
            controller.onClose()
        } else if (app != previous && controller.isOpen && !askOpen) {
            controller.onLeftApp()
        }
        scheduleBubbleUpdate()
    }

    /** The app whose window is in front. Wingman's own overlay windows aren't app windows, so they're skipped. */
    private fun foregroundPackage(): String? {
        val apps = try {
            windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        } catch (e: RuntimeException) {
            return null
        }
        val top = apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.maxByOrNull { it.layer } ?: return null
        return top.root?.packageName?.toString()
    }

    /** Roots of the dating app's windows, bottom to top. Prefers [preferred] if several dating apps are on screen. */
    private fun datingRoots(preferred: DatingApp?): Pair<DatingApp, List<AccessibilityNodeInfo>>? {
        val found = windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedBy { it.layer }
            .mapNotNull { w -> w.root?.let { root -> DatingApp.fromPackage(root.packageName)?.let { it to root } } }
        if (found.isEmpty()) return null
        val app = preferred?.takeIf { p -> found.any { it.first == p } } ?: found.last().first
        return app to found.filter { it.first == app }.map { it.second }
    }

    // ---- The bubble ----

    private fun scheduleBubbleUpdate() {
        main.removeCallbacks(bubbleUpdate)
        main.post(bubbleUpdate)
    }

    private fun updateBubble() {
        if (!connected) return
        val app = currentApp
        val wanted = screenOn && app != null && app != snoozed && store.bubbleEnabled && !controller.isOpen && !askOpen
        val view = bubble
        when {
            wanted && view == null -> addBubble()
            wanted && view != null -> view.visibility = if (hiddenForShot) View.INVISIBLE else View.VISIBLE
            !wanted && view != null -> removeBubble()
        }
    }

    /** Called by the settings screen when the bubble is switched on or off. */
    fun refreshBubble() = scheduleBubbleUpdate()

    private fun addBubble() {
        val size = dp(BUBBLE_DP)
        val (w, h) = areaSize()
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (store.bubbleOnLeft) 0 else (w - size).coerceAtLeast(0)
            y = (store.bubbleY * h).roundToInt().coerceIn(0, (h - size).coerceAtLeast(0))
        }
        val view = BubbleView(ui, this)
        try {
            wm.addView(view, params)
        } catch (e: RuntimeException) {
            return
        }
        bubble = view
        bubbleParams = params
    }

    private fun removeBubble() {
        snap?.cancel()
        bubble?.let { view ->
            try {
                wm.removeView(view)
            } catch (e: RuntimeException) {
                // Already gone.
            }
        }
        bubble = null
        bubbleParams = null
    }

    override fun onBubbleTap() {
        if (!capturing) controller.onBubbleTap()
    }

    override fun onBubbleLongPress() {
        if (!capturing) controller.onBubbleLongPress()
    }

    override fun onBubbleDragStart() {
        snap?.cancel()
        bubbleParams?.let {
            dragStartX = it.x
            dragStartY = it.y
        }
        dragArea = areaSize()
    }

    override fun onBubbleDrag(dx: Float, dy: Float) {
        val view = bubble ?: return
        val params = bubbleParams ?: return
        val (w, h) = dragArea
        params.x = (dragStartX + dx).roundToInt().coerceIn(0, (w - params.width).coerceAtLeast(0))
        params.y = (dragStartY + dy).roundToInt().coerceIn(0, (h - params.height).coerceAtLeast(0))
        relayout(view, params)
    }

    override fun onBubbleDrop() {
        val view = bubble ?: return
        val params = bubbleParams ?: return
        val (w, h) = dragArea
        val left = params.x + params.width / 2 < w / 2
        store.bubbleOnLeft = left
        store.bubbleY = params.y.toFloat() / h.coerceAtLeast(1)
        snap = ValueAnimator.ofInt(params.x, if (left) 0 else (w - params.width).coerceAtLeast(0)).apply {
            duration = 180
            addUpdateListener {
                params.x = it.animatedValue as Int
                if (bubble === view) relayout(view, params)
            }
            start()
        }
    }

    private fun relayout(view: View, params: WindowManager.LayoutParams) {
        try {
            wm.updateViewLayout(view, params)
        } catch (e: RuntimeException) {
            // The bubble was removed meanwhile.
        }
    }

    /** The area the bubble can sit in: the screen minus the status and navigation bars. */
    private fun areaSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = wm.currentWindowMetrics
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val w = metrics.bounds.width() - bars.left - bars.right
            val h = metrics.bounds.height() - bars.top - bars.bottom
            if (w > 0 && h > 0) return w to h
        }
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    @Suppress("DEPRECATION")
    private fun realSize(): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    // ---- Device: what the panel asks the phone to do ----

    override val canCapture = true

    override fun capture(onShot: () -> Unit, done: (CapturedScreen?) -> Unit) {
        if (capturing || !connected) return
        capturing = true
        val preferred = currentApp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setHiddenForShot(true)
            // Whichever comes first: the screenshot, or giving up on it and reading the text alone.
            val shot = object {
                var handled = false
                val timeout = Runnable { finish(null) }

                fun finish(bitmap: Bitmap?) {
                    if (handled) {
                        bitmap?.recycle()
                        return
                    }
                    handled = true
                    main.removeCallbacks(timeout)
                    afterShot(bitmap, preferred, onShot, done)
                }
            }
            main.postDelayed(shot.timeout, SHOT_DELAY_MS + SHOT_TIMEOUT_MS)
            main.postDelayed({ if (connected) Screenshots.take(this) { shot.finish(it) } else shot.finish(null) }, SHOT_DELAY_MS)
        } else {
            afterShot(null, preferred, onShot, done)
        }
    }

    private fun afterShot(shot: Bitmap?, preferred: DatingApp?, onShot: () -> Unit, done: (CapturedScreen?) -> Unit) {
        setHiddenForShot(false)
        if (!connected) {
            shot?.recycle()
            capturing = false
            return
        }
        onShot()
        Work.background {
            val image = shot?.let {
                try {
                    Screenshots.encode(it)
                } catch (e: RuntimeException) {
                    null
                } finally {
                    it.recycle()
                }
            }
            val screen = try {
                readScreen(image, preferred)
            } catch (e: RuntimeException) {
                null
            }
            main.post {
                capturing = false
                if (connected) done(screen)
            }
        }
    }

    private fun setHiddenForShot(hidden: Boolean) {
        hiddenForShot = hidden
        val visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        sheetView?.visibility = visibility
        barView?.visibility = visibility
        // The bubble comes back (or not) once the panel has decided what to show.
        if (hidden) bubble?.visibility = View.INVISIBLE else scheduleBubbleUpdate()
    }

    /** Runs off the main thread. */
    private fun readScreen(shot: String?, preferred: DatingApp?): CapturedScreen? {
        val (app, roots) = datingRoots(preferred) ?: return null
        val (w, h) = realSize()
        val snapshot = ScreenReader.read(roots.map(::AndroidNode), app, w, h)
        return CapturedScreen.from(snapshot, shot)
    }

    override fun useReply(text: String) {
        val box = try {
            findMessageBox()
        } catch (e: RuntimeException) {
            null
        }
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        // The one thing Wingman does in the dating app: put the reply in the message box. You press Send.
        val filled = box != null && box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (filled) {
            toast("Added to the message box. Check it, then tap Send.")
        } else {
            setClip(text)
            toast("Couldn't fill the message box, so the reply is copied. Long-press the box and tap Paste.")
        }
    }

    /** The dating app's message box: the focused text box, or else the lowest one on screen. Never a password field. */
    private fun findMessageBox(): AccessibilityNodeInfo? {
        val app = currentApp ?: return null
        findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
            if (focused.isEditable && !focused.isPassword && DatingApp.fromPackage(focused.packageName) == app) return focused
        }
        val boxes = mutableListOf<AccessibilityNodeInfo>()
        val budget = intArrayOf(4000)
        datingRoots(app)?.second?.forEach { collectTextBoxes(it, boxes, budget, 0) }
        return pickMessageBox(boxes, ::boundsOf) { it.isFocused }
    }

    private fun collectTextBoxes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>, budget: IntArray, depth: Int) {
        if (depth > 80 || budget[0]-- <= 0 || !node.isVisibleToUser) return
        if (node.isEditable) {
            if (!node.isPassword) out += node
            return
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { collectTextBoxes(it, out, budget, depth + 1) }
    }

    override fun copy(text: String) {
        setClip(text)
        // Android 13+ shows its own "Copied" message.
        if (Build.VERSION.SDK_INT < 33) toast("Copied")
    }

    private fun setClip(text: String) {
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Wingman reply", text))
    }

    override fun ask(kind: AskKind, title: String, initial: String) {
        askOpen = true
        pendingAnswer = null
        removeSheetWindow()
        scheduleBubbleUpdate()
        val intent = Intent(this, AskActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(AskActivity.EXTRA_KIND, kind.name)
            .putExtra(AskActivity.EXTRA_TITLE, title)
            .putExtra(AskActivity.EXTRA_TEXT, initial)
        try {
            startActivity(intent)
        } catch (e: RuntimeException) {
            askOpen = false
            controller.onAsked(kind, null)
        }
    }

    /** From [AskActivity]: what you typed, or null if you cancelled. Applied once the dating app is back in front. */
    fun onAsked(kind: AskKind, text: String?) {
        if (!connected || !askOpen) return
        pendingAnswer = kind to text
        main.removeCallbacks(answerFallback)
        main.postDelayed(answerFallback, 1500)
        scheduleCheck(150)
    }

    private fun applyAnswer(app: DatingApp?) {
        val (kind, text) = pendingAnswer ?: return
        pendingAnswer = null
        askOpen = false
        main.removeCallbacks(answerFallback)
        if (app != null) controller.onAsked(kind, text) else controller.onClose()
        scheduleBubbleUpdate()
    }

    override fun showSheet(panel: PanelView) {
        if (!connected || askOpen) return // shown again when the text box closes
        if (sheetView === panel) return
        removeSheetWindow()
        panel.padForSystemBars()
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            0, // focusable, so the Back gesture closes the panel instead of going back in the dating app
            PixelFormat.TRANSLUCENT,
        )
        try {
            wm.addView(panel, params)
            sheetView = panel
        } catch (e: RuntimeException) {
            toast("Wingman couldn't open its panel. Try turning the bubble off and on in Wingman.")
        }
        scheduleBubbleUpdate()
    }

    override fun hideSheet() {
        removeSheetWindow()
        scheduleBubbleUpdate()
    }

    private fun removeSheetWindow() {
        sheetView?.let { view ->
            try {
                wm.removeView(view)
            } catch (e: RuntimeException) {
                // Already gone.
            }
        }
        sheetView = null
    }

    override fun showBar(bar: CaptureBar) {
        if (!connected || barView === bar) return
        removeBarWindow()
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable: you keep scrolling the profile underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP }
        try {
            wm.addView(bar, params)
            barView = bar
        } catch (e: RuntimeException) {
            toast("Wingman couldn't show its bar.")
        }
        scheduleBubbleUpdate()
    }

    override fun hideBar() {
        removeBarWindow()
        scheduleBubbleUpdate()
    }

    private fun removeBarWindow() {
        barView?.let { view ->
            try {
                wm.removeView(view)
            } catch (e: RuntimeException) {
                // Already gone.
            }
        }
        barView = null
    }

    override fun toast(message: String) {
        Toast.makeText(ui, message, if (message.length > 60) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    override fun openSettings() {
        try {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) {
            toast("Open the Wingman app to change settings.")
        }
    }

    override fun snoozeBubble() {
        val app = currentApp ?: return
        snoozed = app
        scheduleBubbleUpdate()
        toast("Bubble hidden until you next open ${app.label}. You can turn it off for good in the Wingman app.")
    }
}
