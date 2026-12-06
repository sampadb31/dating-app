package app.wingman

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class Icon { CLOSE, MORE, REFRESH, SPARKLE, BACK }

/** Simple line icons drawn in code, so they look the same on every phone. */
class IconDrawable(private val icon: Icon, color: Int, private val density: Float, private val scale: Float = 0.22f) : Drawable() {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val r = min(b.width(), b.height()) * scale
        when (icon) {
            Icon.CLOSE -> {
                canvas.drawLine(cx - r, cy - r, cx + r, cy + r, stroke)
                canvas.drawLine(cx + r, cy - r, cx - r, cy + r, stroke)
            }
            Icon.MORE -> for (i in -1..1) canvas.drawCircle(cx + i * r, cy, 2f * density, fill)
            Icon.REFRESH -> {
                canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -60f, 290f, false, stroke)
                // Arrowhead at the end of the arc, pointing along it.
                val end = Math.toRadians(230.0)
                val ex = cx + r * cos(end).toFloat()
                val ey = cy + r * sin(end).toFloat()
                val tangent = end + Math.PI / 2
                val head = r * 0.55f
                path.reset()
                path.moveTo(ex + head * cos(tangent).toFloat(), ey + head * sin(tangent).toFloat())
                path.lineTo(ex + head * 0.6f * cos(end).toFloat(), ey + head * 0.6f * sin(end).toFloat())
                path.lineTo(ex - head * 0.6f * cos(end).toFloat(), ey - head * 0.6f * sin(end).toFloat())
                path.close()
                canvas.drawPath(path, fill)
            }
            Icon.SPARKLE -> {
                val inner = r * 0.28f
                path.reset()
                path.moveTo(cx, cy - r)
                path.lineTo(cx + inner, cy - inner)
                path.lineTo(cx + r, cy)
                path.lineTo(cx + inner, cy + inner)
                path.lineTo(cx, cy + r)
                path.lineTo(cx - inner, cy + inner)
                path.lineTo(cx - r, cy)
                path.lineTo(cx - inner, cy - inner)
                path.close()
                canvas.drawPath(path, fill)
            }
            Icon.BACK -> {
                canvas.drawLine(cx + r * 0.45f, cy - r, cx - r * 0.45f, cy, stroke)
                canvas.drawLine(cx - r * 0.45f, cy, cx + r * 0.45f, cy + r, stroke)
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        stroke.alpha = alpha
        fill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        stroke.colorFilter = colorFilter
        fill.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
