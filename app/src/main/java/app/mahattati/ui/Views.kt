package app.mahattati.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.mahattati.R

internal const val INK = 0xFF1B2A25.toInt()
internal const val MUTED = 0xFF5A6B64.toInt()
internal const val ALERT = 0xFFB3401E.toInt()

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

internal fun Context.text(value: String, size: Float, color: Int = INK, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

internal fun Context.card(vararg children: View, onClick: (() -> Unit)? = null) =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(12).toFloat()
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        children.forEach { addView(it) }
        if (onClick != null) setOnClickListener { onClick() }
    }

internal fun Context.primaryButton(label: String, onClick: () -> Unit) = Button(this).apply {
    text = label
    textSize = 16f
    setTextColor(Color.WHITE)
    background = GradientDrawable().apply {
        setColor(getColor(R.color.brand))
        cornerRadius = dp(12).toFloat()
    }
    layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(10) }
    setOnClickListener { onClick() }
}

/** Sets a scrolling right-to-left column as the content, and returns it. */
internal fun Activity.column(): LinearLayout {
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }
    setContentView(ScrollView(this).apply {
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setBackgroundColor(0xFFEFF4F1.toInt())
        addView(column)
    })
    window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
    return column
}
