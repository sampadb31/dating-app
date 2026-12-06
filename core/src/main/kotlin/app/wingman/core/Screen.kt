package app.wingman.core

/** A rectangle on the screen, in pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    fun clipTo(screenWidth: Int, screenHeight: Int) = Box(
        left.coerceIn(0, screenWidth),
        top.coerceIn(0, screenHeight),
        right.coerceIn(0, screenWidth),
        bottom.coerceIn(0, screenHeight),
    )
}

enum class ItemKind { TEXT, IMAGE, TEXT_BOX }

/** One piece of text, an image, or a box you can type in, read from the screen. */
data class ScreenItem(
    val text: String,
    val box: Box,
    val kind: ItemKind = ItemKind.TEXT,
    /** Index into [ScreenSnapshot.areas] of the scrolling area this item is in, or -1. */
    val area: Int = -1,
    /** The app's internal name for the element when it hints at who sent a message, e.g. "message_incoming". */
    val hint: String = "",
    /** True when the text came from an accessibility label rather than text drawn on screen. */
    val fromLabel: Boolean = false,
)

/** Everything Wingman read from the dating app's windows. */
data class ScreenSnapshot(
    val app: DatingApp?,
    val width: Int,
    val height: Int,
    /** Scrolling containers on screen, such as the chat thread or a profile. */
    val areas: List<Box>,
    val items: List<ScreenItem>,
) {
    /** The title in the app's top bar, which in a chat is usually the match's name. */
    fun title(): String? = items.asSequence()
        .filter { it.kind == ItemKind.TEXT && !it.fromLabel && it.area == -1 }
        .filter { it.box.top < height * 0.16 && it.text.length in 2..40 && !TIME_LIKE.matches(it.text) }
        .sortedWith(compareBy({ it.box.top }, { it.box.left }))
        .firstOrNull()?.text
}

/**
 * One node of an app's view tree, as Android's accessibility API reports it.
 * The app module wraps AccessibilityNodeInfo in this so the reading logic can be tested here.
 */
interface UiNode {
    val text: String?
    val label: String?
    val className: String?
    val viewId: String?
    val box: Box
    val isVisible: Boolean
    val isEditable: Boolean
    val isScrollable: Boolean
    val isPassword: Boolean
    fun children(): List<UiNode>
}

internal val TIME_LIKE = Regex(
    "^(\\d{1,2}[:.]\\d{2}(\\s?[ap]\\.?m\\.?)?|yesterday|today|now|just now|active now|online|\\d{1,2}\\s?(s|m|min|mins|h|hr|hrs|d|w)( ago)?)$",
    RegexOption.IGNORE_CASE,
)

private val HINT_WORDS = setOf(
    "incoming", "outgoing", "inbound", "outbound", "received", "receiver", "recipient", "sent", "sender",
    "self", "own", "mine", "my", "me", "other", "others", "partner", "their", "them", "you", "your",
    "in", "out", "left", "right", "local", "remote",
)
private val CAMEL_BOUNDARY = Regex("(?<=[a-z0-9])(?=[A-Z])")

/**
 * Returns the short view id (e.g. "chat_message_incoming") when its words hint at who sent a
 * message, or "" otherwise. Ids that say nothing about direction would only add noise.
 */
fun viewIdHint(viewId: String?): String {
    val name = viewId?.substringAfter(":id/")?.trim().orEmpty()
    if (name.isEmpty()) return ""
    val words = name.split('_', '-', '.', '/').flatMap { it.split(CAMEL_BOUNDARY) }.map { it.lowercase() }
    return if (words.any { it in HINT_WORDS }) name else ""
}

private val WHITESPACE = Regex("[\\s\\u200B\\u200C\\u200D\\uFEFF]+")

internal fun cleanText(text: CharSequence?): String = text?.toString()?.replace(WHITESPACE, " ")?.trim().orEmpty()

/** Turns an app's view tree into a [ScreenSnapshot]. */
object ScreenReader {
    const val MAX_NODES = 5000
    const val MAX_DEPTH = 80

    fun read(roots: List<UiNode>, app: DatingApp?, width: Int, height: Int): ScreenSnapshot {
        val walker = Walker(width, height)
        for (root in roots) walker.visit(root, area = -1, depth = 0)
        return ScreenSnapshot(app, width, height, walker.areas, walker.items.distinct())
    }

    private class Walker(val width: Int, val height: Int) {
        val areas = mutableListOf<Box>()
        val items = mutableListOf<ScreenItem>()
        private var visited = 0

        /** Visits a node and its children. Returns how many text items the subtree produced. */
        fun visit(node: UiNode, area: Int, depth: Int): Int {
            if (depth > MAX_DEPTH || visited >= MAX_NODES) return 0
            visited++
            if (!node.isVisible) return 0
            val box = node.box.clipTo(width, height)
            if (box.isEmpty) return 0

            var myArea = area
            if (node.isScrollable && box.height >= height * 0.05) {
                areas += box
                myArea = areas.lastIndex
            }
            if (node.isEditable) {
                // A box the user types in, like the message box. Its contents (a draft) are never read.
                items += ScreenItem("", box, ItemKind.TEXT_BOX, myArea)
                return 1
            }

            // Screen-reader-only text sits in 1-2 pixel boxes; skip it like the browser version does.
            val tiny = box.width <= 2 || box.height <= 2
            var produced = 0
            val text = cleanText(node.text)
            if (text.isNotEmpty() && !node.isPassword && !tiny) {
                items += ScreenItem(text, box, ItemKind.TEXT, myArea, viewIdHint(node.viewId))
                produced++
            }
            for (child in node.children()) produced += visit(child, myArea, depth + 1)

            if (text.isEmpty() && !tiny) {
                val label = cleanText(node.label)
                if (isImage(node)) {
                    val big = box.width >= width * 0.3 && box.height >= height * 0.15
                    if (label.isNotEmpty() || big) items += ScreenItem(label, box, ItemKind.IMAGE, myArea)
                } else if (label.isNotEmpty() && produced == 0) {
                    // Apps often put a whole message in a row's label and hide the text inside it.
                    // Use the label only when nothing inside produced text, so nothing is read twice.
                    items += ScreenItem(label, box, ItemKind.TEXT, myArea, viewIdHint(node.viewId), fromLabel = true)
                    produced++
                }
            }
            return produced
        }

        private fun isImage(node: UiNode): Boolean {
            val cls = node.className ?: return false
            return cls.endsWith("ImageView") || cls.endsWith(".Image")
        }
    }
}

/** Formats a [ScreenSnapshot] as the text version of the screen that Claude reads. */
object ScreenText {
    const val MAX_LINES_PER_AREA = 220
    const val MAX_ITEM_CHARS = 600
    const val MAX_TOTAL_CHARS = 28_000

    data class Side(val tag: Char, val leftPct: Int, val rightPct: Int)

    /**
     * Where an item sits across its area: R(ight), L(eft) or W(ide), plus how far across it reaches.
     * Same thresholds as the browser version.
     */
    fun side(box: Box, area: Box): Side {
        val w = area.width.coerceAtLeast(1).toDouble()
        val relLeft = (box.left - area.left) / w
        val relRight = (box.right - area.left) / w
        val tag = when {
            relLeft >= 0.28 && relRight >= 0.72 -> 'R'
            relLeft <= 0.28 && relRight <= 0.72 -> 'L'
            else -> 'W'
        }
        return Side(tag, pct(relLeft), pct(relRight))
    }

    fun format(snapshot: ScreenSnapshot): String {
        val screen = Box(0, 0, snapshot.width, snapshot.height)
        val byArea = snapshot.items.groupBy { if (it.area in snapshot.areas.indices) it.area else -1 }
        // Fixed parts of the screen first (they hold the top bar with the match's name),
        // then the scrolling areas from top to bottom.
        val order = byArea.keys.sortedWith(
            compareBy<Int>({ it != -1 }, { snapshot.areas.getOrNull(it)?.top ?: 0 }, { snapshot.areas.getOrNull(it)?.left ?: 0 }),
        )

        class Section(val header: String, val lines: ArrayDeque<String>, var dropped: Int)

        var number = 0
        val sections = order.map { key ->
            val bounds = snapshot.areas.getOrNull(key) ?: screen
            val header = if (key == -1) {
                "## Fixed parts of the screen (not scrolling)"
            } else {
                number++
                val w = snapshot.width.coerceAtLeast(1).toDouble()
                "## Area $number: scrolling, x ${pct(bounds.left / w)}-${pct(bounds.right / w)}%, y ${bounds.top}-${bounds.bottom}"
            }
            val items = byArea.getValue(key).sortedWith(compareBy({ it.box.top }, { it.box.left }))
            val lines = ArrayDeque(items.map { line(it, bounds) })
            var dropped = 0
            // Keep the newest lines: in a chat, the oldest messages are at the top.
            while (lines.size > MAX_LINES_PER_AREA) {
                lines.removeFirst()
                dropped++
            }
            Section(header, lines, dropped)
        }

        var total = sections.sumOf { section -> section.header.length + section.lines.sumOf { it.length + 1 } }
        while (total > MAX_TOTAL_CHARS) {
            val biggest = sections.filter { it.lines.isNotEmpty() }.maxByOrNull { it.lines.size } ?: break
            total -= biggest.lines.removeFirst().length + 1
            biggest.dropped++
        }

        return buildString {
            append("Screen: ${snapshot.width}x${snapshot.height} px")
            if (sections.isEmpty()) append("\n(Nothing readable on the screen.)")
            for (section in sections) {
                append("\n\n").append(section.header)
                if (section.dropped > 0) append("\n(${section.dropped} earlier lines not included)")
                for (l in section.lines) append('\n').append(l)
            }
        }
    }

    private fun line(item: ScreenItem, area: Box): String {
        val side = side(item.box, area)
        val body = when (item.kind) {
            ItemKind.TEXT -> clip(item.text)
            ItemKind.IMAGE -> if (item.text.isEmpty()) "[photo]" else "[photo: ${clip(item.text)}]"
            ItemKind.TEXT_BOX -> "[text box]"
        }
        val hint = if (item.hint.isNotEmpty()) " {id: ${item.hint}}" else ""
        return "y${item.box.top} ${side.tag} ${side.leftPct}-${side.rightPct}% | $body$hint"
    }

    private fun clip(text: String) = if (text.length > MAX_ITEM_CHARS) text.take(MAX_ITEM_CHARS) + "…" else text

    private fun pct(fraction: Double) = Math.round(fraction.coerceIn(0.0, 1.0) * 100).toInt()
}

/** Picks the box to type a reply into: the focused one, otherwise the lowest one on screen. */
fun <T> pickMessageBox(candidates: List<T>, box: (T) -> Box, focused: (T) -> Boolean): T? =
    candidates.firstOrNull(focused) ?: candidates.maxByOrNull { box(it).bottom }

/** What Wingman captured when you tapped the bubble. */
data class CapturedScreen(
    val app: DatingApp?,
    val width: Int,
    val height: Int,
    /** The text version of the screen, from [ScreenText.format]. */
    val text: String,
    /** JPEG screenshot, base64-encoded, or null when Android didn't allow one. */
    val screenshotBase64: String?,
    /** The top bar's title (usually the match's name), used to find saved notes. */
    val title: String? = null,
) {
    companion object {
        fun from(snapshot: ScreenSnapshot, screenshotBase64: String?) = CapturedScreen(
            app = snapshot.app,
            width = snapshot.width,
            height = snapshot.height,
            text = ScreenText.format(snapshot),
            screenshotBase64 = screenshotBase64,
            title = snapshot.title(),
        )
    }
}
