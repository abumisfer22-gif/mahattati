package app.mahattati.ui

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mahattati.R

private const val OUTLINE = 0xFFB9BBD3.toInt()

/** An outlined input whose [label] sits on the top border. */
class Field(
    context: Context, label: String, hint: String, iconId: Int, value: String?, type: Int,
) : FrameLayout(context) {
    val input = EditText(context).apply {
        this.hint = hint
        inputType = type
        setText(value.orEmpty())
        setSelection(text.length)
        textSize = 17f
        typeface = context.resources.getFont(R.font.tajawal)
        setTextColor(INK)
        setHintTextColor(0xFF777B98.toInt())
        background = null
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        imeOptions = EditorInfo.IME_ACTION_NEXT
    }
    val value get() = input.text.toString().trim()

    init {
        val outline = context.box(Color.WHITE, 12, OUTLINE)
        val body = context.row(
            context.iconView(iconId, MUTED, 26),
            input.params(0, -2, 1f, start = 6),
        ).apply {
            background = outline
            pad(14, 6)
            minimumHeight = dp(58)
        }
        addView(body, LayoutParams(-1, -2).apply { topMargin = dp(9) })
        addView(
            context.text(label, 13f).apply {
                setBackgroundColor(Color.WHITE)
                pad(6, 0)
                labelFor = View.generateViewId().also { input.id = it }
            },
            LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { marginStart = dp(44) }
        )
        onChange { input.error = null }
        input.setOnFocusChangeListener { _, focused ->
            outline.setStroke(dp(if (focused) 2 else 1), if (focused) BRAND else OUTLINE)
        }
    }

    fun onChange(action: () -> Unit) = input.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun afterTextChanged(s: Editable?) = action()
    })

    /** Shows [message] on the field; returns false so that a save can end with it. */
    fun reject(message: String): Boolean {
        input.error = message
        input.requestFocus()
        return false
    }

    private fun dp(value: Int) = context.dp(value)
}

/** A form that slides up from the bottom. [onSave] returns false to keep it open. */
class Sheet(
    context: Context,
    title: String,
    iconId: Int,
    fields: List<View>,
    subtitle: String? = null,
    onDelete: (() -> Unit)? = null,
    onSave: () -> Boolean,
) : Dialog(context, R.style.Sheet) {
    init {
        val c = context
        val handle = View(c).apply {
            background = c.box(OUTLINE, 3)
            layoutParams = LinearLayout.LayoutParams(c.dp(44), c.dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        val close = c.iconView(R.drawable.ic_x, INK, 48, "إغلاق").apply {
            setPadding(c.dp(11), c.dp(11), c.dp(11), c.dp(11))
            tap { dismiss() }
        }
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(handle)
            addView(
                c.row(
                    c.text(title, 21f, INK, bold = true)
                        .icons(c.icon(iconId, INK, 28), gap = 10).params(0, weight = 1f),
                    close,
                ).params(-1, top = 8)
            )
        }
        val form = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            if (subtitle != null) addView(c.text(subtitle, 15f, MUTED))
            fields.forEach { addView(it.params(-1, top = 10)) }
            addView(
                c.row(
                    c.sheetButton("إلغاء", false) { dismiss() }.params(0, -1, 1f),
                    c.sheetButton("حفظ", true) { if (onSave()) dismiss() }.params(0, -1, 2f, start = 14),
                ).params(-1, top = 18)
            )
            if (onDelete != null) {
                addView(c.text("حذف", 16f, ALERT).apply {
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    gravity = Gravity.CENTER
                    tap {
                        dismiss()
                        onDelete()
                    }
                }.params(-1, top = 6))
            }
        }
        fields.filterIsInstance<Field>().last().input.imeOptions = EditorInfo.IME_ACTION_DONE
        val radius = c.dp(24).toFloat()
        val sheet = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            pad(20, 10)
            addView(top)
            addView(ScrollView(c).apply { addView(form) }, LinearLayout.LayoutParams(-1, -2, 1f))
            setPaddingRelative(paddingStart, paddingTop, paddingEnd, c.dp(18))
        }
        dragToClose(top, sheet)
        setContentView(sheet)
        window!!.apply {
            setLayout(-1, -2)
            setGravity(Gravity.BOTTOM)
            setSoftInputMode(SOFT_INPUT_ADJUST_RESIZE or SOFT_INPUT_STATE_HIDDEN)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun dragToClose(grip: View, sheet: View) {
        var from = 0f
        grip.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> from = e.rawY
                MotionEvent.ACTION_MOVE -> sheet.translationY = maxOf(0f, e.rawY - from)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    if (sheet.translationY > context.dp(90)) dismiss()
                    else sheet.animate().translationY(0f)
            }
            true
        }
    }
}

private fun Context.sheetButton(label: String, primary: Boolean, onClick: () -> Unit) =
    text(label, 18f, if (primary) Color.WHITE else MUTED, bold = true).apply {
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        background = if (primary) box(BRAND, 12) else box(Color.WHITE, 12, OUTLINE)
        pad(8, 12)
        tap(onClick)
    }
