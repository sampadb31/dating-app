package app.wingman

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.annotation.TargetApi
import app.wingman.core.Box
import app.wingman.core.UiNode
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** One view in the dating app's window, as Android's accessibility API reports it. */
class AndroidNode(private val node: AccessibilityNodeInfo) : UiNode {
    // A text box's contents are your unsent draft: never read them.
    override val text: String? get() = if (node.isEditable) null else node.text?.toString()
    override val label: String? get() = node.contentDescription?.toString()
    override val className: String? get() = node.className?.toString()
    override val viewId: String? get() = node.viewIdResourceName
    override val box: Box by lazy { boundsOf(node) }
    override val isVisible: Boolean get() = node.isVisibleToUser
    override val isEditable: Boolean get() = node.isEditable
    override val isScrollable: Boolean get() = node.isScrollable
    override val isPassword: Boolean get() = node.isPassword

    override fun children(): List<UiNode> = (0 until node.childCount).mapNotNull { i -> node.getChild(i)?.let(::AndroidNode) }
}

fun boundsOf(node: AccessibilityNodeInfo): Box {
    val r = Rect()
    node.getBoundsInScreen(r)
    return Box(r.left, r.top, r.right, r.bottom)
}

/** Takes the screenshot that goes with the screen text, and shrinks it for Claude. */
object Screenshots {
    /**
     * Takes a screenshot of the whole screen; [done] gets null if Android refuses (a secure screen, for example).
     * Android allows about one screenshot a second, so a refusal for that reason is retried once.
     */
    @TargetApi(Build.VERSION_CODES.R)
    fun take(service: AccessibilityService, done: (Bitmap?) -> Unit) = take(service, retries = 1, done = done)

    @TargetApi(Build.VERSION_CODES.R)
    private fun take(service: AccessibilityService, retries: Int, done: (Bitmap?) -> Unit) {
        try {
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                service.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        val bitmap = try {
                            Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.let { hardware ->
                                hardware.copy(Bitmap.Config.ARGB_8888, false).also { hardware.recycle() }
                            }
                        } catch (e: RuntimeException) {
                            null
                        } finally {
                            buffer.close()
                        }
                        done(bitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT && retries > 0) {
                            Handler(Looper.getMainLooper()).postDelayed({ take(service, retries - 1, done) }, 1100)
                        } else {
                            done(null)
                        }
                    }
                },
            )
        } catch (e: RuntimeException) {
            done(null)
        }
    }

    /** JPEG, at most [maxLongEdge] px on the long side, as base64. Null for a blank (all black) screen. */
    fun encode(bitmap: Bitmap, maxLongEdge: Int = 1600, quality: Int = 80): String? {
        if (looksBlank(bitmap)) return null
        val scale = minOf(1f, maxLongEdge.toFloat() / max(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt(), true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Apps that block screenshots come back black; those are left out and Claude works from the text. */
    private fun looksBlank(bitmap: Bitmap): Boolean {
        val stepX = max(1, bitmap.width / 24)
        val stepY = max(1, bitmap.height / 48)
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                val c = bitmap.getPixel(x, y)
                if ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF) > 30) return false
                x += stepX
            }
            y += stepY
        }
        return true
    }
}
