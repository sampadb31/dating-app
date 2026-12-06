package app.wingman

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/** Colors for light and dark mode. The whole UI is built in code, so these are the only theme. */
class Palette(val dark: Boolean) {
    val accent = if (dark) 0xFFA18CFF.toInt() else 0xFF5B3FE0.toInt()
    val onAccent = if (dark) 0xFF1A1033.toInt() else Color.WHITE
    val accentSoft = if (dark) 0xFF2D2550.toInt() else 0xFFEDE8FF.toInt()
    val bg = if (dark) 0xFF121117.toInt() else 0xFFF6F5FA.toInt()
    val surface = if (dark) 0xFF1D1C24.toInt() else Color.WHITE
    val surface2 = if (dark) 0xFF2A2932.toInt() else 0xFFF0EFF5.toInt()
    val text = if (dark) 0xFFF1F0F5.toInt() else 0xFF1B1A22.toInt()
    val muted = if (dark) 0xFFA9A7B5.toInt() else 0xFF6B6978.toInt()
    val border = if (dark) 0xFF3A3944.toInt() else 0xFFE2E0EA.toInt()
    val warnBg = if (dark) 0xFF3A2E14.toInt() else 0xFFFFF4DB.toInt()
    val warnText = if (dark) 0xFFFFD98A.toInt() else 0xFF6E4A00.toInt()
    val error = if (dark) 0xFFFF9B9B.toInt() else 0xFFB3261E.toInt()
    val good = if (dark) 0xFF7EE2A8.toInt() else 0xFF1E7B47.toInt()
    val scrim = 0x8A000000.toInt()

    companion object {
        fun of(context: Context) = Palette(
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES,
        )
    }
}

enum class ButtonStyle { PRIMARY, SECONDARY, OUTLINE, QUIET }

/** Small helpers for building views in code. */
class Ui(val context: Context) {
    val p = Palette.of(context)

    fun dp(value: Number): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()

    fun shape(color: Int, radiusDp: Number, strokeColor: Int? = null): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    fun pressable(color: Int, radiusDp: Number, strokeColor: Int? = null): Drawable {
        val ripple = if (p.dark) 0x33FFFFFF else 0x1F000000
        return RippleDrawable(ColorStateList.valueOf(ripple), shape(color, radiusDp, strokeColor), shape(Color.WHITE, radiusDp))
    }

    fun text(value: CharSequence, sizeSp: Float = 15f, color: Int = p.text, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(0f, 1.15f)
        }

    fun title(value: CharSequence) = text(value, 17f, bold = true)

    fun caption(value: CharSequence) = text(value, 13f, p.muted)

    fun button(label: CharSequence, style: ButtonStyle = ButtonStyle.SECONDARY, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            minHeight = dp(42)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            val (bg, fg, stroke) = when (style) {
                ButtonStyle.PRIMARY -> Triple(p.accent, p.onAccent, null)
                ButtonStyle.SECONDARY -> Triple(p.accentSoft, p.text, null)
                ButtonStyle.OUTLINE -> Triple(Color.TRANSPARENT, p.text, p.border)
                ButtonStyle.QUIET -> Triple(Color.TRANSPARENT, p.accent, null)
            }
            background = pressable(bg, 21, stroke)
            setTextColor(fg)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    /** A round icon-like button made of a single character, for the panel's header. */
    fun iconButton(symbol: String, description: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = symbol
        contentDescription = description
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setTextColor(p.muted)
        background = pressable(Color.TRANSPARENT, 22)
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun chip(label: CharSequence, selected: Boolean = false, onClick: (() -> Unit)? = null): TextView = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = pressable(if (selected) p.accent else p.surface2, 17)
        setTextColor(if (selected) p.onAccent else p.text)
        if (onClick != null) {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    fun vertical(paddingDp: Int = 0): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = dp(paddingDp)
        setPadding(pad, pad, pad, pad)
    }

    fun row(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun card(color: Int = p.surface2): LinearLayout = vertical(14).apply { background = shape(color, 16) }

    /** A row of chips that scrolls sideways when it doesn't fit. */
    fun chipRow(chips: List<View>): HorizontalScrollView = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        val inner = row()
        chips.forEachIndexed { i, chip -> inner.addView(chip, wrap().apply { if (i > 0) marginStart = dp(8) }) }
        addView(inner)
    }

    /** A row of buttons that wraps onto more lines on narrow screens. */
    fun buttonRow(buttons: List<View>): FlowLayout = FlowLayout(context, dp(8)).apply { buttons.forEach { addView(it) } }

    fun field(hint: CharSequence, multiline: Boolean = false): EditText = EditText(context).apply {
        this.hint = hint
        setTextColor(p.text)
        setHintTextColor(p.muted)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        background = shape(p.surface2, 12, p.border)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            (if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        if (multiline) {
            minLines = 2
            maxLines = 8
            gravity = Gravity.TOP or Gravity.START
        }
    }

    fun spacer(heightDp: Int): View = View(context).apply { layoutParams = LinearLayout.LayoutParams(1, dp(heightDp)) }

    fun wrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    fun fill() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
}

/** Adds [child] below the previous child with a top margin. */
fun LinearLayout.add(child: View, topDp: Int = 0, params: LinearLayout.LayoutParams? = null): View {
    val lp = params ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    lp.topMargin = (topDp * resources.displayMetrics.density).toInt()
    addView(child, lp)
    return child
}

/**
 * Keeps a view's content clear of the status bar, navigation bar and keyboard. Only needed from
 * Android 15, where apps are drawn edge to edge; on older versions Android already does this.
 */
fun View.padForSystemBars() {
    if (Build.VERSION.SDK_INT < 35) return
    val left = paddingLeft
    val top = paddingTop
    val right = paddingRight
    val bottom = paddingBottom
    setOnApplyWindowInsetsListener { v, insets ->
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        v.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
        insets
    }
    requestApplyInsets()
}

/** Lays children out left to right and wraps to a new line when the row is full. */
class FlowLayout(context: Context, private val gap: Int) : ViewGroup(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineHeight = 0
        var usedWidth = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            child.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + child.measuredWidth > maxWidth) {
                x = 0
                y += lineHeight + gap
                lineHeight = 0
            }
            x += child.measuredWidth + gap
            usedWidth = maxOf(usedWidth, x - gap)
            lineHeight = maxOf(lineHeight, child.measuredHeight)
        }
        val height = y + lineHeight + paddingTop + paddingBottom
        val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(widthMeasureSpec) else usedWidth + paddingLeft + paddingRight
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxWidth = r - l - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineHeight = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            if (x > 0 && x + child.measuredWidth > maxWidth) {
                x = 0
                y += lineHeight + gap
                lineHeight = 0
            }
            child.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + child.measuredWidth, paddingTop + y + child.measuredHeight)
            x += child.measuredWidth + gap
            lineHeight = maxOf(lineHeight, child.measuredHeight)
        }
    }
}

/** "≈ 2.1¢" or "≈ $1.20": what a read cost, for the panel's footer. */
fun formatCost(usd: Double): String = when {
    usd <= 0.0 -> "free"
    usd < 0.01 -> "under 1¢"
    usd < 1.0 -> "≈ " + String.format(java.util.Locale.US, "%.1f", usd * 100).removeSuffix(".0") + "¢"
    else -> "≈ $" + String.format(java.util.Locale.US, "%.2f", usd)
}
