package app.wingman

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/** The round Wingman button that floats over the dating app. Tap for replies, hold for the menu, drag to move it. */
class BubbleView(context: Context, private val listener: Listener) : View(context) {
    interface Listener {
        fun onBubbleTap()
        fun onBubbleLongPress()
        fun onBubbleDragStart()
        fun onBubbleDrag(dx: Float, dy: Float)
        fun onBubbleDrop()
    }

    private val density = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5B3FE0.toInt()
        setShadowLayer(4f * density, 0f, 1.5f * density, 0x66000000)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.WHITE
    }
    private val sparkle = IconDrawable(Icon.SPARKLE, Color.WHITE, density, 0.26f)

    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var longPressed = false
    private val longPress = Runnable {
        longPressed = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        setPressedLook(false)
        listener.onBubbleLongPress()
    }

    init {
        // The shadow needs a software layer; the bubble is small, so this costs nothing noticeable.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = "Wingman: get reply ideas. Hold for more options."
        isClickable = true
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f - 5f * density
        canvas.drawCircle(cx, cy, r, fill)
        canvas.drawCircle(cx, cy, r - ring.strokeWidth / 2f, ring)
        sparkle.setBounds(0, 0, width, height)
        sparkle.draw(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                dragging = false
                longPressed = false
                setPressedLook(true)
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                listener.onBubbleDragStart()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && !longPressed && hypot(dx, dy) > slop) {
                    dragging = true
                    removeCallbacks(longPress)
                    setPressedLook(false)
                }
                if (dragging) listener.onBubbleDrag(dx, dy)
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                setPressedLook(false)
                when {
                    dragging -> listener.onBubbleDrop()
                    !longPressed -> performClick()
                }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                setPressedLook(false)
                if (dragging) listener.onBubbleDrop()
                dragging = false
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        listener.onBubbleTap()
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }

    private fun setPressedLook(pressed: Boolean) {
        val scale = if (pressed) 0.9f else 1f
        animate().scaleX(scale).scaleY(scale).setDuration(90).start()
    }
}
