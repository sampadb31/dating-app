package app.wingman

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.wingman.core.AboutMe
import app.wingman.core.Answer
import app.wingman.core.CapturedScreen
import app.wingman.core.ChatLine
import app.wingman.core.DatingApp
import app.wingman.core.Demo
import app.wingman.core.GeminiModel
import app.wingman.core.GeminiService
import app.wingman.core.LearnMode
import app.wingman.core.MatchMemory
import app.wingman.core.ProfileAnalysis
import app.wingman.core.Reply
import app.wingman.core.SuggestRequest
import app.wingman.core.Suggestions
import app.wingman.core.Tone
import app.wingman.core.Tweak
import app.wingman.core.UserProfile
import app.wingman.core.WingmanException
import app.wingman.core.matchKey
import java.util.concurrent.Executors

/** Runs Claude calls off the main thread and hands the results back on it. */
object Work {
    private val pool = Executors.newFixedThreadPool(2) { r -> Thread(r, "wingman-work").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())

    class Job {
        @Volatile
        var cancelled = false
            private set

        fun cancel() {
            cancelled = true
        }
    }

    fun <T> run(work: () -> T, done: (Result<T>) -> Unit): Job {
        val job = Job()
        pool.execute {
            val result = try {
                Result.success(work())
            } catch (e: Throwable) {
                Result.failure(GeminiService.friendlyError(e))
            }
            main.post { if (!job.cancelled) done(result) }
        }
        return job
    }

    fun background(work: () -> Unit) = pool.execute(work)
}

/** Where answers come from: Google Gemini, or sample data for the demo. */
interface Backend {
    val isDemo: Boolean
    fun suggest(me: UserProfile, memory: MatchMemory?, screen: CapturedScreen, request: SuggestRequest): Answer<Suggestions>
    fun analyzeProfile(me: UserProfile, screens: List<CapturedScreen>): Answer<ProfileAnalysis>
    fun learnMe(screen: CapturedScreen, mode: LearnMode): Answer<AboutMe>
    fun tweak(me: UserProfile, reply: String, tweak: Tweak, conversation: List<ChatLine>): Answer<String>
}

class GeminiBackend(private val store: Store) : Backend {
    override val isDemo = false
    private var client: GeminiService? = null
    private var clientFor: Pair<String, GeminiModel>? = null

    /** One client per key and model; a new one is made when either changes in settings. */
    @Synchronized
    private fun gemini(): GeminiService {
        val wanted = store.apiKey to store.model
        client?.let { if (clientFor == wanted) return it }
        client?.close()
        return GeminiService(wanted.first, wanted.second).also {
            client = it
            clientFor = wanted
        }
    }

    override fun suggest(me: UserProfile, memory: MatchMemory?, screen: CapturedScreen, request: SuggestRequest) =
        gemini().suggest(me, memory, screen, request)

    override fun analyzeProfile(me: UserProfile, screens: List<CapturedScreen>) = gemini().analyzeProfile(me, screens)

    override fun learnMe(screen: CapturedScreen, mode: LearnMode) = gemini().learnMe(screen, mode)

    override fun tweak(me: UserProfile, reply: String, tweak: Tweak, conversation: List<ChatLine>) =
        gemini().tweak(me, reply, tweak, "", conversation)
}

class DemoBackend : Backend {
    override val isDemo = true

    private fun <T> slowly(data: T): Answer<T> {
        Thread.sleep(900)
        return Answer(data, "demo", 0.0)
    }

    override fun suggest(me: UserProfile, memory: MatchMemory?, screen: CapturedScreen, request: SuggestRequest) =
        slowly(Demo.suggestions.copy(replies = Demo.suggestions.replies.take(request.count)))

    override fun analyzeProfile(me: UserProfile, screens: List<CapturedScreen>) = slowly(Demo.profile)

    override fun learnMe(screen: CapturedScreen, mode: LearnMode) = slowly(Demo.aboutMe)

    override fun tweak(me: UserProfile, reply: String, tweak: Tweak, conversation: List<ChatLine>) = slowly(Demo.tweak(reply))
}

enum class AskKind(val hint: String, val action: String, val multiline: Boolean) {
    INTENT("e.g. say I'm free Saturday, or ask about their trip", "Get replies", false),
    NOTES("e.g. has a dog called Bruno, we joked about Goa", "Save", true),
}

/** What the panel needs from the phone: the overlay service, or the demo dialog. */
interface Device {
    /** False in the demo, which has no dating app to read. */
    val canCapture: Boolean

    /**
     * Reads the dating app's screen with Wingman's own windows hidden. [onShot] runs once the
     * screenshot is taken (Wingman's windows are back), [done] once the screen is read (null if no dating app is open).
     */
    fun capture(onShot: () -> Unit, done: (CapturedScreen?) -> Unit)

    /** Puts [text] in the dating app's message box (or copies it if that fails) and tells the user. */
    fun useReply(text: String)
    fun copy(text: String)
    fun ask(kind: AskKind, title: String, initial: String)
    fun showSheet(panel: PanelView)
    fun hideSheet()
    fun showBar(bar: CaptureBar)
    fun hideBar()
    fun toast(message: String)
    fun openSettings()
    fun snoozeBubble()
}

/** The panel's logic: what to read, what to ask Claude, and what to show. */
class PanelController(
    private val context: Context,
    private val store: Store,
    private val backend: Backend,
    private val device: Device,
) : PanelActions, BarActions {
    companion object {
        const val MAX_PROFILE_PARTS = 4
    }

    private var panel: PanelView? = null
    private val bar by lazy { CaptureBar(context, this) }
    private var state: PanelState? = null
    private var beforeMenu: PanelState? = null
    private var job: Work.Job? = null
    private var retry: (() -> Unit)? = null

    private var screen: CapturedScreen? = null
    private var result: Suggestions? = null
    private var replies: List<Reply> = emptyList()
    private var repliesFooter = ""
    private var request = SuggestRequest()
    private var analysis: ProfileAnalysis? = null
    private var analysisFooter = ""
    private var captureMode: CaptureMode? = null
    private val parts = mutableListOf<CapturedScreen>()

    /** True while the panel or the capture bar is open (including while the notes box is open). */
    val isOpen: Boolean get() = state != null || captureMode != null

    // ---- Entry points ----

    /** The bubble was tapped: read the screen and suggest replies. */
    fun onBubbleTap() {
        if (isOpen) {
            onClose()
            return
        }
        startSession()
        captureThenSuggest()
    }

    /** The bubble was held: show the menu without reading anything. */
    fun onBubbleLongPress() {
        if (isOpen) return
        startSession()
        beforeMenu = null
        show(PanelState.Menu(canGoBack = false))
    }

    /** The user left the dating app. */
    fun onLeftApp() {
        if (isOpen) onClose()
    }

    private fun startSession() {
        panel = null // a fresh panel picks up light/dark mode changes
        request = store.defaultRequest()
        screen = null
        result = null
        replies = emptyList()
        analysis = null
        parts.clear()
    }

    // ---- Replies ----

    private fun captureThenSuggest() {
        job?.cancel()
        device.capture(
            onShot = { show(PanelState.Loading("Reading the chat…")) },
            done = { captured ->
                if (captured == null) {
                    retry = null
                    show(PanelState.Failed("Open a chat in Bumble, Tinder or Hinge, then tap the bubble.", WingmanException.Kind.OTHER, canRetry = false))
                } else {
                    screen = captured
                    suggest("Reading the chat…")
                }
            },
        )
    }

    private fun suggest(loading: String) {
        val current = screen ?: return captureThenSuggest()
        if (!backend.isDemo && store.apiKey.isBlank()) {
            retry = null
            show(PanelState.Failed("Add your Google Gemini API key in the Wingman app first.", WingmanException.Kind.NO_KEY, canRetry = false))
            return
        }
        job?.cancel()
        retry = { suggest(loading) }
        show(PanelState.Loading(loading))
        val me = store.me
        val memory = store.memory(matchKey(current.app, result?.matchName?.ifBlank { null } ?: current.title))
        val req = request
        job = Work.run({ backend.suggest(me, memory, current, req) }) { outcome ->
            outcome.onSuccess { answer ->
                record(answer)
                result = answer.data
                replies = answer.data.replies
                repliesFooter = footerFor(answer)
                showReplies()
            }.onFailure(::fail)
        }
    }

    private fun showReplies(busy: Int = -1) {
        val r = result ?: return
        val name = r.matchName.ifBlank { screen?.title.orEmpty() }
        val hasNotes = store.memory(matchKey(screen?.app, name))?.notes?.isNotBlank() == true
        show(PanelState.Replies(r, replies, request, busy, repliesFooter, name, hasNotes))
    }

    override fun onRefresh() = captureThenSuggest()

    override fun onRetry() {
        retry?.invoke() ?: onClose()
    }

    override fun onUse(text: String) {
        device.useReply(text)
        onClose()
    }

    override fun onCopy(text: String) = device.copy(text)

    override fun onTweak(index: Int, tweak: Tweak) {
        val reply = replies.getOrNull(index) ?: return
        val conversation = result?.conversation.orEmpty()
        job?.cancel()
        showReplies(busy = index)
        val me = store.me
        job = Work.run({ backend.tweak(me, reply.text, tweak, conversation) }) { outcome ->
            outcome.onSuccess { answer ->
                record(answer)
                if (answer.data.isNotBlank()) replies = replies.toMutableList().also { it[index] = reply.copy(text = answer.data) }
                showReplies()
            }.onFailure { e ->
                device.toast(e.message ?: "Couldn't rewrite that one.")
                showReplies()
            }
        }
    }

    override fun onTone(tone: Tone) {
        if (tone == request.tone) return
        request = request.copy(tone = tone)
        if (!backend.isDemo) store.tone = tone
        suggest("Writing ${tone.label.lowercase()} replies…")
    }

    override fun onToggleDate() {
        request = request.copy(towardDate = !request.towardDate)
        if (!backend.isDemo) store.towardDate = request.towardDate
        suggest(if (request.towardDate) "Steering toward a date…" else "Writing replies…")
    }

    override fun onToggleThinkHarder() {
        request = request.copy(thinkHarder = !request.thinkHarder)
        if (!backend.isDemo) store.thinkHarder = request.thinkHarder
        suggest(if (request.thinkHarder) "Thinking harder…" else "Writing replies…")
    }

    override fun onAskIntent() = device.ask(AskKind.INTENT, "What do you want to say?", request.intent)

    override fun onClearIntent() {
        request = request.copy(intent = "")
        suggest("Writing replies…")
    }

    /** The answer from the text box opened by [Device.ask]; null if the user cancelled. */
    fun onAsked(kind: AskKind, text: String?) {
        val current = state ?: return
        when (kind) {
            AskKind.INTENT ->
                if (text.isNullOrBlank()) {
                    show(current)
                } else {
                    request = request.copy(intent = text.trim())
                    suggest("Writing replies about that…")
                }
            AskKind.NOTES -> {
                if (text != null) saveNotes(text.trim())
                when (current) {
                    is PanelState.Profile -> showProfile()
                    is PanelState.Replies -> showReplies()
                    else -> show(current)
                }
            }
        }
    }

    // ---- Her profile ----

    override fun onAnalyzeProfile() {
        job?.cancel()
        val current = screen
        if (!device.canCapture) {
            analyze(listOfNotNull(current ?: demoScreen()))
            return
        }
        parts.clear()
        if (result?.pageType == "profile" && current != null) parts += current
        enterBar(CaptureMode.HER_PROFILE)
    }

    private fun enterBar(mode: CaptureMode) {
        captureMode = mode
        state = null
        device.hideSheet()
        bar.render(mode, parts.size, MAX_PROFILE_PARTS)
        device.showBar(bar)
    }

    override fun onBarAdd() {
        val mode = captureMode ?: return
        device.capture(onShot = {}) { captured ->
            if (captureMode != mode) return@capture
            if (captured == null) {
                device.toast("Couldn't read the screen. Make sure the dating app is open.")
                return@capture
            }
            when (mode) {
                CaptureMode.HER_PROFILE -> {
                    parts += captured
                    if (parts.size >= MAX_PROFILE_PARTS) {
                        analyze(parts.toList())
                    } else {
                        device.toast("Added part ${parts.size}")
                        bar.render(mode, parts.size, MAX_PROFILE_PARTS)
                    }
                }
                CaptureMode.MY_PROFILE -> learn(captured, LearnMode.PROFILE)
                CaptureMode.MY_CHAT -> learn(captured, LearnMode.STYLE)
            }
        }
    }

    override fun onBarDone() {
        if (parts.isNotEmpty()) analyze(parts.toList())
    }

    override fun onBarCancel() = onClose()

    private fun analyze(screens: List<CapturedScreen>) {
        captureMode = null
        device.hideBar()
        if (!backend.isDemo && store.apiKey.isBlank()) {
            retry = null
            show(PanelState.Failed("Add your Google Gemini API key in the Wingman app first.", WingmanException.Kind.NO_KEY, canRetry = false))
            return
        }
        retry = { analyze(screens) }
        show(PanelState.Loading("Reading the profile…"))
        val me = store.me
        job = Work.run({ backend.analyzeProfile(me, screens) }) { outcome ->
            outcome.onSuccess { answer ->
                record(answer)
                analysis = answer.data
                analysisFooter = footerFor(answer)
                if (screen == null) screen = screens.first()
                if (!backend.isDemo) {
                    val name = answer.data.name.ifBlank { currentName().orEmpty() }
                    matchKey(screens.first().app, name)?.let { key ->
                        val existing = store.memory(key)
                        store.saveMemory(key, answer.data.toMemory(notes = existing?.notes.orEmpty()).copy(name = name))
                    }
                }
                showProfile()
            }.onFailure(::fail)
        }
    }

    private fun showProfile() {
        val a = analysis ?: return
        val notes = store.memory(matchKey(screen?.app, a.name.ifBlank { currentName() }))?.notes.orEmpty()
        show(PanelState.Profile(a, notes, analysisFooter, canGoBack = result != null))
    }

    override fun onEditNotes() {
        val name = currentName()
        if (name == null) {
            device.toast("Wingman couldn't tell who this is. Open your chat with them and try again.")
            return
        }
        val notes = store.memory(matchKey(screen?.app, name))?.notes.orEmpty()
        device.ask(AskKind.NOTES, "Notes about $name", notes)
    }

    private fun saveNotes(text: String) {
        val name = currentName() ?: return
        if (backend.isDemo) {
            device.toast("Demo: notes aren't saved.")
            return
        }
        val key = matchKey(screen?.app, name) ?: return
        val existing = store.memory(key) ?: MatchMemory(name = name)
        store.saveMemory(key, existing.copy(notes = text))
        device.toast(if (text.isBlank()) "Notes cleared" else "Saved. Wingman will use this in replies to $name.")
    }

    private fun currentName(): String? =
        listOfNotNull(
            analysis?.name.takeIf { state is PanelState.Profile },
            result?.matchName,
            analysis?.name,
            screen?.title,
        ).firstOrNull { it.isNotBlank() }

    // ---- Learning about the user ----

    override fun onLearn(mode: LearnMode) {
        job?.cancel()
        val current = screen
        when {
            !device.canCapture -> learn(current ?: demoScreen(), mode)
            mode == LearnMode.STYLE && result?.pageType == "chat" && current != null -> learn(current, mode)
            mode == LearnMode.STYLE -> enterBar(CaptureMode.MY_CHAT)
            else -> enterBar(CaptureMode.MY_PROFILE)
        }
    }

    private fun learn(captured: CapturedScreen, mode: LearnMode) {
        captureMode = null
        device.hideBar()
        if (!backend.isDemo && store.apiKey.isBlank()) {
            retry = null
            show(PanelState.Failed("Add your Google Gemini API key in the Wingman app first.", WingmanException.Kind.NO_KEY, canRetry = false))
            return
        }
        retry = { learn(captured, mode) }
        show(PanelState.Loading(if (mode == LearnMode.STYLE) "Learning how you text…" else "Reading your profile…"))
        job = Work.run({ backend.learnMe(captured, mode) }) { outcome ->
            outcome.onSuccess { answer ->
                record(answer)
                val learned = answer.data
                val nothing = learned.about.isBlank() && learned.style.isBlank() && learned.examples.isEmpty() && learned.interests.isEmpty()
                if (nothing) {
                    show(
                        PanelState.Done(
                            "Nothing to learn here",
                            if (mode == LearnMode.STYLE) "Wingman couldn't find messages you sent on this screen. Open a chat where you've written a few messages and try again."
                            else "This doesn't look like your profile. Open your own profile in the app and try again.",
                        ),
                    )
                    return@onSuccess
                }
                if (!backend.isDemo) store.me = store.me.learn(learned, mode)
                val lines = mutableListOf<String>()
                if (learned.style.isNotBlank()) lines += "How you text: ${learned.style}"
                if (learned.about.isNotBlank()) lines += "About you: ${learned.about}"
                if (learned.interests.isNotEmpty()) lines += "Interests: ${learned.interests.joinToString(", ")}"
                if (learned.examples.isNotEmpty()) lines += "Saved ${learned.examples.size} of your messages as examples of your voice."
                lines += if (backend.isDemo) "Demo: your profile wasn't changed." else "You can edit this anytime in the Wingman app."
                show(PanelState.Done("Updated your profile", lines.joinToString("\n\n")))
            }.onFailure(::fail)
        }
    }

    // ---- Menu and closing ----

    override fun onMenu() {
        val current = state
        if (current is PanelState.Menu) {
            onBack()
            return
        }
        beforeMenu = current?.takeUnless { it is PanelState.Loading }
        show(PanelState.Menu(canGoBack = beforeMenu != null))
    }

    override fun onBack() {
        when (val current = state) {
            is PanelState.Menu -> beforeMenu?.let { show(it) } ?: onClose()
            is PanelState.Profile -> if (current.canGoBack) showReplies() else onClose()
            else -> onClose()
        }
    }

    override fun onHideBubble() {
        onClose()
        device.snoozeBubble()
    }

    override fun onOpenSettings() {
        onClose()
        device.openSettings()
    }

    override fun onClose() {
        job?.cancel()
        job = null
        state = null
        captureMode = null
        parts.clear()
        device.hideSheet()
        device.hideBar()
    }

    // ---- Helpers ----

    private fun show(newState: PanelState) {
        state = newState
        val view = panel ?: PanelView(context, this).also { panel = it }
        view.render(newState)
        device.showSheet(view)
    }

    private fun fail(e: Throwable) {
        val error = e as? WingmanException ?: GeminiService.friendlyError(e)
        show(PanelState.Failed(error.message ?: "Something went wrong.", error.kind, canRetry = retry != null))
    }

    private fun record(answer: Answer<*>) {
        if (!backend.isDemo) store.addSpend(answer.cost)
    }

    private fun footerFor(answer: Answer<*>): String {
        if (backend.isDemo) return "Demo: sample data. Nothing was read or sent."
        val requested = store.model
        val name = GeminiModel.entries.firstOrNull { it.id == answer.model }?.label?.substringBefore(" (") ?: answer.model
        val fallback = if (answer.model != requested.id) " (alternate version)" else ""
        return "${formatCost(answer.cost)} · $name$fallback"
    }

    private fun demoScreen() = CapturedScreen(DatingApp.BUMBLE, 1080, 2400, "(demo)", null, "Ananya")
}
