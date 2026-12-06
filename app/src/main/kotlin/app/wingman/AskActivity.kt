package app.wingman

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText

/**
 * The small box for typing what you want to say, or notes about a match. It's a separate screen
 * because the panel floats above the keyboard and can't take typing itself.
 */
class AskActivity : Activity() {
    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
    }

    private var kind = AskKind.INTENT
    private var answered = false
    private lateinit var input: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = AskKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) } ?: AskKind.INTENT
        val ui = Ui(this)
        val root = ui.vertical(20)
        root.add(ui.title(intent.getStringExtra(EXTRA_TITLE) ?: "Wingman"))

        input = ui.field(kind.hint, multiline = kind.multiline).apply {
            setText(intent.getStringExtra(EXTRA_TEXT).orEmpty())
            setSelection(text.length)
            if (!kind.multiline) {
                // Wraps long text but keeps the keyboard's Go key.
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setHorizontallyScrolling(false)
                maxLines = 4
                imeOptions = EditorInfo.IME_ACTION_GO
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_GO) {
                        submit()
                        true
                    } else {
                        false
                    }
                }
            }
        }
        root.add(input, 14)
        if (kind == AskKind.NOTES) root.add(ui.caption("Saved on this phone only. Wingman uses them in replies to this match."), 6)

        val buttons = ui.row().apply { gravity = Gravity.END }
        buttons.addView(ui.button("Cancel", ButtonStyle.QUIET) { answer(null) })
        buttons.addView(ui.button(kind.action, ButtonStyle.PRIMARY) { submit() }, ui.wrap().apply { marginStart = ui.dp(8) })
        root.add(buttons, 16)

        setContentView(root)
        window.setBackgroundDrawable(ui.shape(ui.p.surface, 24))
        window.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        input.requestFocus()
    }

    private fun submit() {
        val text = input.text.toString().trim()
        // An empty request means "never mind"; empty notes clear the notes.
        answer(if (kind == AskKind.INTENT && text.isEmpty()) null else text)
    }

    private fun answer(text: String?) {
        if (answered) return
        answered = true
        WingmanService.instance?.onAsked(kind, text)
        finish()
    }

    override fun onStop() {
        super.onStop()
        // Left for another app or the screen went off: treat it as Cancel so the panel doesn't wait.
        if (!isChangingConfigurations) answer(null)
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) answer(null)
        super.onDestroy()
    }
}
