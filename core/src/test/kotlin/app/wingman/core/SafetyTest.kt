package app.wingman.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wingman suggests; the user sends. These checks fail the build if the app's code ever gains a way
 * to tap, swipe, scroll or press keys in another app, or performs any action other than filling in text.
 */
class SafetyTest {
    private val appSources: List<File> by lazy {
        val dir = File("../app/src/main")
        assertTrue(dir.isDirectory, "app sources not found at ${dir.absolutePath}")
        dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml") }.toList()
    }

    @Test
    fun `the app never taps, swipes, scrolls or presses keys in other apps`() {
        assertTrue(appSources.any { it.extension == "kt" }, "no Kotlin sources found")
        val forbidden = listOf(
            "ACTION_CLICK", "ACTION_LONG_CLICK", "ACTION_IME_ENTER", "KEYCODE_ENTER",
            "ACTION_SCROLL_FORWARD", "ACTION_SCROLL_BACKWARD", "ACTION_SCROLL_TO_POSITION", "ACTION_DISMISS",
            "performGlobalAction", "dispatchGesture", "GestureDescription",
            "canPerformGestures", "flagRequestFilterKeyEvents", "canRequestFilterKeyEvents",
        )
        for (file in appSources) {
            val text = file.readText()
            for (word in forbidden) assertFalse(word in text, "${file.path} uses $word")
        }
    }

    @Test
    fun `the only action performed on another app's views is setting text`() {
        val calls = appSources.filter { it.extension == "kt" }.flatMap { file ->
            Regex("performAction\\(([^)]*)\\)").findAll(file.readText()).map { file.name to it.groupValues[1] }.toList()
        }
        assertTrue(calls.isNotEmpty(), "expected the message box to be filled with performAction(ACTION_SET_TEXT, ...)")
        for ((file, args) in calls) assertTrue("ACTION_SET_TEXT" in args, "$file calls performAction($args)")
    }

    @Test
    fun `the accessibility service can't press keys or make gestures`() {
        val config = appSources.single { it.name == "wingman_accessibility.xml" }.readText()
        assertFalse("canPerformGestures=\"true\"" in config)
        assertFalse("canRequestFilterKeyEvents=\"true\"" in config)
        assertTrue("canTakeScreenshot=\"true\"" in config)
    }
}
