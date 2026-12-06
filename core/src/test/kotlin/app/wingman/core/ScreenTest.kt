package app.wingman.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakeNode(
    override val text: String? = null,
    override val label: String? = null,
    override val className: String? = "android.widget.TextView",
    override val viewId: String? = null,
    override val box: Box,
    override val isVisible: Boolean = true,
    override val isEditable: Boolean = false,
    override val isScrollable: Boolean = false,
    override val isPassword: Boolean = false,
    private val kids: List<FakeNode> = emptyList(),
) : UiNode {
    override fun children(): List<UiNode> = kids
}

private const val W = 1080
private const val H = 2400

/** A chat screen laid out like the dating apps: top bar, message thread, message box. */
fun chatScreen(): List<UiNode> = listOf(
    FakeNode(
        className = "android.widget.FrameLayout",
        box = Box(0, 0, W, H),
        kids = listOf(
            FakeNode(
                className = "android.view.ViewGroup",
                box = Box(0, 80, W, 260),
                kids = listOf(
                    FakeNode(label = "Back", className = "android.widget.ImageButton", box = Box(20, 120, 140, 220)),
                    FakeNode(label = "Ananya's photo", className = "android.widget.ImageView", box = Box(150, 120, 230, 200)),
                    FakeNode(text = "Ananya", box = Box(250, 115, 520, 185)),
                    FakeNode(text = "Active now", box = Box(250, 190, 420, 235)),
                ),
            ),
            FakeNode(
                className = "androidx.recyclerview.widget.RecyclerView",
                viewId = "com.bumble.app:id/chat_list",
                isScrollable = true,
                box = Box(0, 260, W, 2150),
                kids = listOf(
                    FakeNode(text = "Yesterday 9:41 PM", box = Box(380, 300, 700, 340)),
                    FakeNode(
                        className = "android.view.ViewGroup",
                        box = Box(0, 360, W, 480),
                        kids = listOf(
                            FakeNode(
                                text = "Your opening move answer made me laugh 😂",
                                viewId = "com.bumble.app:id/message_text_incoming",
                                box = Box(60, 380, 700, 460),
                            ),
                        ),
                    ),
                    FakeNode(text = "glad someone appreciates my humor", box = Box(520, 500, 1020, 580)),
                    // A row whose message is only in its accessibility label (the text inside is hidden).
                    FakeNode(
                        label = "Okay important question. Pani puri or biryani?",
                        className = "android.view.ViewGroup",
                        box = Box(40, 600, 640, 740),
                        kids = listOf(FakeNode(text = "Okay important question.", isVisible = false, box = Box(60, 620, 600, 720))),
                    ),
                    // Screen-reader-only text in a 1px box.
                    FakeNode(text = "Message read", box = Box(100, 760, 101, 761)),
                ),
            ),
            FakeNode(
                text = "half-typed draft nobody should read",
                className = "android.widget.EditText",
                isEditable = true,
                box = Box(40, 2180, 880, 2300),
            ),
            FakeNode(label = "Send", className = "android.widget.ImageButton", box = Box(900, 2180, 1040, 2300)),
        ),
    ),
)

class ScreenTest {
    private fun read(roots: List<UiNode>) = ScreenReader.read(roots, DatingApp.BUMBLE, W, H)

    @Test
    fun `chat screen is read with sides, areas and the message box but never the draft`() {
        val snapshot = read(chatScreen())
        val text = ScreenText.format(snapshot)

        assertTrue(text.startsWith("Screen: 1080x2400 px"), text)
        assertTrue("## Fixed parts of the screen (not scrolling)" in text, text)
        assertTrue("## Area 1: scrolling, x 0-100%, y 260-2150" in text, text)
        assertTrue("y380 L 6-65% | Your opening move answer made me laugh 😂 {id: message_text_incoming}" in text, text)
        assertTrue("y500 R 48-94% | glad someone appreciates my humor" in text, text)
        assertTrue("y300 W 35-65% | Yesterday 9:41 PM" in text, text)
        assertTrue("| Okay important question. Pani puri or biryani?" in text, text)
        assertTrue("y2180 L 4-81% | [text box]" in text || "| [text box]" in text, text)
        assertTrue("[photo: Ananya's photo]" in text, text)
        assertTrue("| Send" in text, text)

        assertFalse("half-typed draft" in text, "the draft in the message box must never be read")
        assertFalse("Message read" in text, "1px screen-reader text is skipped")
        assertEquals(1, Regex("Okay important question").findAll(text).count(), "hidden text inside a labelled row isn't read twice")
    }

    @Test
    fun `fixed parts come first and lines are in screen order`() {
        val text = ScreenText.format(read(chatScreen()))
        assertTrue(text.indexOf("## Fixed parts") < text.indexOf("## Area 1"))
        assertTrue(text.indexOf("| Ananya") < text.indexOf("| Active now"))
        assertTrue(text.indexOf("Your opening move") < text.indexOf("glad someone"))
    }

    @Test
    fun `title is the top bar text, not a button label or status`() {
        assertEquals("Ananya", read(chatScreen()).title())
        val noTitle = read(listOf(FakeNode(label = "Back", className = "android.widget.ImageButton", box = Box(0, 100, 100, 200))))
        assertNull(noTitle.title())
    }

    @Test
    fun `labels are used only when nothing inside has text`() {
        val roots = listOf(
            FakeNode(
                label = "Message from Riya: see you saturday",
                className = "android.view.ViewGroup",
                box = Box(0, 300, W, 400),
                kids = listOf(FakeNode(text = "see you saturday", box = Box(40, 320, 500, 380))),
            ),
        )
        val text = ScreenText.format(read(roots))
        assertTrue("| see you saturday" in text)
        assertFalse("Message from Riya" in text)
    }

    @Test
    fun `invisible, empty, password and off-screen nodes are skipped`() {
        val roots = listOf(
            FakeNode(text = "hidden", isVisible = false, box = Box(0, 0, 500, 100)),
            FakeNode(text = "zero size", box = Box(10, 10, 10, 10)),
            FakeNode(text = "secret", isPassword = true, box = Box(0, 200, 500, 300)),
            FakeNode(text = "below the screen", box = Box(0, H + 10, 500, H + 100)),
            FakeNode(text = "kept", box = Box(0, 400, 500, 500)),
        )
        val text = ScreenText.format(read(roots))
        assertTrue("| kept" in text)
        for (gone in listOf("hidden", "zero size", "secret", "below the screen")) assertFalse(gone in text, gone)
    }

    @Test
    fun `large unlabelled photos are marked, small icons are not`() {
        val roots = listOf(
            FakeNode(className = "android.widget.ImageView", box = Box(0, 0, W, 1200)),
            FakeNode(className = "android.widget.ImageView", box = Box(0, 1300, 60, 1360)),
        )
        val text = ScreenText.format(read(roots))
        assertEquals(1, Regex("\\[photo]").findAll(text).count(), text)
    }

    @Test
    fun `each area keeps its newest 220 lines`() {
        val messages = (0 until 300).map { FakeNode(text = "message $it", box = Box(40, 300 + it * 5, 600, 304 + it * 5)) }
        val roots = listOf(FakeNode(className = "android.widget.ScrollView", isScrollable = true, box = Box(0, 260, W, 2150), kids = messages))
        val text = ScreenText.format(read(roots))
        assertTrue("(80 earlier lines not included)" in text, text.take(300))
        assertFalse("| message 79\n" in text)
        assertTrue("| message 80\n" in text)
        assertTrue(text.endsWith("| message 299"))
    }

    @Test
    fun `total size stays under the limit and long texts are clipped`() {
        val long = "x".repeat(700)
        val areas = (0 until 3).map { a ->
            FakeNode(
                className = "android.widget.ScrollView",
                isScrollable = true,
                box = Box(a * 360, 260, a * 360 + 360, 2150),
                kids = (0 until 200).map { FakeNode(text = "$a-$it $long", box = Box(a * 360, 300 + it * 9, a * 360 + 300, 308 + it * 9)) },
            )
        }
        val text = ScreenText.format(read(areas))
        assertTrue(text.length <= ScreenText.MAX_TOTAL_CHARS + 500, "length ${text.length}")
        assertTrue("x".repeat(ScreenText.MAX_ITEM_CHARS - 10) in text)
        assertFalse("x".repeat(ScreenText.MAX_ITEM_CHARS + 1) in text)
        assertTrue("…" in text)
    }

    @Test
    fun `view ids are kept only when they hint at who sent a message`() {
        assertEquals("chat_message_incoming", viewIdHint("com.bumble.app:id/chat_message_incoming"))
        assertEquals("messageTextOutgoing", viewIdHint("com.tinder:id/messageTextOutgoing"))
        assertEquals("bubble_me", viewIdHint("co.hinge.app:id/bubble_me"))
        assertEquals("", viewIdHint("com.bumble.app:id/toolbar_title"))
        assertEquals("", viewIdHint("com.bumble.app:id/chat_list"))
        assertEquals("", viewIdHint(null))
    }

    @Test
    fun `side tags follow the browser thresholds`() {
        val area = Box(0, 0, 1000, 2000)
        assertEquals('L', ScreenText.side(Box(50, 0, 600, 10), area).tag)
        assertEquals('R', ScreenText.side(Box(450, 0, 950, 10), area).tag)
        assertEquals('W', ScreenText.side(Box(350, 0, 650, 10), area).tag)
        assertEquals('W', ScreenText.side(Box(50, 0, 950, 10), area).tag)
    }

    @Test
    fun `the focused text box wins, otherwise the lowest one`() {
        data class Field(val box: Box, val focused: Boolean)
        val search = Field(Box(0, 100, W, 200), focused = false)
        val message = Field(Box(0, 2200, W, 2300), focused = false)
        assertEquals(message, pickMessageBox(listOf(search, message), { it.box }, { it.focused }))
        val focusedSearch = search.copy(focused = true)
        assertEquals(focusedSearch, pickMessageBox(listOf(focusedSearch, message), { it.box }, { it.focused }))
        assertNull(pickMessageBox(emptyList<Field>(), { it.box }, { it.focused }))
    }

    @Test
    fun `captured screen carries text, title and screenshot`() {
        val screen = CapturedScreen.from(read(chatScreen()), screenshotBase64 = "abc")
        assertEquals("Ananya", screen.title)
        assertEquals(DatingApp.BUMBLE, screen.app)
        assertTrue(screen.text.contains("## Area 1"))
    }

    @Test
    fun `dating apps are recognised by package name`() {
        assertEquals(DatingApp.BUMBLE, DatingApp.fromPackage("com.bumble.app"))
        assertEquals(DatingApp.TINDER, DatingApp.fromPackage("com.tinder"))
        assertEquals(DatingApp.HINGE, DatingApp.fromPackage("co.hinge.app"))
        assertNull(DatingApp.fromPackage("com.whatsapp"))
        assertNull(DatingApp.fromPackage(null))
    }
}
