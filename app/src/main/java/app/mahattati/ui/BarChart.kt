package app.mahattati.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import app.mahattati.R

/** One bar per month, oldest at the right. The selected bar is dark and shows its value. */
@SuppressLint("ViewConstructor")
class BarChart(
    context: Context,
    private val bars: List<Bar>,
    private val selected: Int,
    private val onSelect: (Int) -> Unit,
) : View(context) {
    /** A null [value] means there is no data for that month. */
    class Bar(val label: String, val value: Double?, val valueText: String)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val font = resources.getFont(R.font.tajawal)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val line = 18 * resources.displayMetrics.density * resources.configuration.fontScale
    private val top = bars.maxOf { it.value ?: 0.0 }

    init {
        contentDescription = bars.joinToString("، ") { "${it.label}: ${if (it.value == null) "لا بيانات" else it.valueText}" }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (context.dp(104) + line * 2).toInt())

    override fun onDraw(canvas: Canvas) {
        val slot = width / bars.size.toFloat()
        val base = height - line
        val room = base - line - context.dp(4)
        val half = minOf(context.dp(24).toFloat(), slot * 0.55f) / 2
        val radius = context.dp(4).toFloat()
        fill.color = LINE
        canvas.drawRect(0f, base, width.toFloat(), base + context.dp(1), fill)
        words.typeface = Typeface.create(font, Typeface.BOLD)
        words.textSize = line * 0.7f
        // One size for all months, set by the longest name.
        val monthSize = words.textSize * minOf(1f, slot * 0.9f / bars.maxOf { words.measureText(it.label) })
        bars.forEachIndexed { i, bar ->
            val x = width - slot * (i + 0.5f)
            val on = i == selected
            write(canvas, bar.label, x, height - line * 0.25f, slot, if (on) INK else MUTED, on, monthSize)
            val value = bar.value
            if (value == null || top <= 0) {
                if (on) write(canvas, "—", x, base - context.dp(6), slot, MUTED, false)
                return@forEachIndexed
            }
            val y = base - (room * value / top).toFloat()
            fill.color = if (on) BRAND else 0xFF9AC4B3.toInt()
            canvas.drawPath(Path().apply {
                addRoundRect(
                    x - half, y, x + half, base,
                    floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f), Path.Direction.CW
                )
            }, fill)
            if (on || value == top) write(canvas, bar.valueText, x, y - context.dp(5), slot * 1.3f, INK, on)
        }
    }

    private fun write(canvas: Canvas, value: String, x: Float, y: Float, room: Float, color: Int, bold: Boolean, size: Float = line * 0.7f) {
        words.color = color
        words.typeface = Typeface.create(font, if (bold) Typeface.BOLD else Typeface.NORMAL)
        words.textSize = size
        val wide = words.measureText(value)
        if (wide > room) words.textSize *= room / wide
        val half = words.measureText(value) / 2
        canvas.drawText(value, x.coerceIn(half, maxOf(half, width - half)), y, words)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            onSelect(((width - event.x) / width * bars.size).toInt().coerceIn(bars.indices))
        }
        return true
    }
}
