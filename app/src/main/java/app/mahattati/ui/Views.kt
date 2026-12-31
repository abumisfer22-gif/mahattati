package app.mahattati.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.mahattati.R
import java.util.Locale

internal const val PAGE = 0xFFF6F7F7.toInt()
internal const val BRAND = 0xFF0B6E4F.toInt()
internal const val MINT = 0xFFE6F0EB.toInt()
internal const val INK = 0xFF2A2F45.toInt()
internal const val MUTED = 0xFF5F6580.toInt()
internal const val LINE = 0xFFE4E6EC.toInt()
internal const val CREAM = 0xFFFFF8E9.toInt()
internal const val AMBER = 0xFFF5D58A.toInt()
internal const val OIL = 0xFFA87408.toInt()
internal const val ALERT = 0xFFB3401E.toInt()

/** Arabic and right-to-left whatever the phone's language, dialogs included. */
abstract class ArabicActivity : Activity() {
    override fun attachBaseContext(base: Context) {
        val config = android.content.res.Configuration(base.resources.configuration)
        config.setLocale(Locale("ar"))
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    /** Lays out a green [header] over a scrolling column, and returns the column. */
    internal fun page(header: View): LinearLayout {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipToPadding = false
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PAGE)
            addView(header)
            addView(
                ScrollView(context).apply { addView(column) },
                LinearLayout.LayoutParams(-1, 0, 1f)
            )
        })
        return column
    }
}

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

internal fun Context.text(value: String, size: Float, color: Int = INK, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        typeface = Typeface.create(resources.getFont(R.font.tajawal), if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

internal fun Context.icon(id: Int, color: Int, size: Int = 24): Drawable =
    getDrawable(id)!!.mutate().apply {
        setTint(color)
        setBounds(0, 0, dp(size), dp(size))
    }

internal fun Context.iconView(id: Int, color: Int, size: Int = 24, description: String? = null) =
    ImageView(this).apply {
        setImageDrawable(icon(id, color, size))
        contentDescription = description
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

internal fun TextView.icons(start: Drawable?, end: Drawable? = null, gap: Int = 8) = apply {
    setCompoundDrawablesRelative(start, null, end, null)
    compoundDrawablePadding = context.dp(gap)
    gravity = Gravity.CENTER_VERTICAL
}

internal fun Context.box(fill: Int, radius: Int, border: Int? = null, dashed: Boolean = false) =
    GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (border != null) {
            val dash = if (dashed) dp(5).toFloat() else 0f
            setStroke(dp(1), border, dash, dash)
        }
    }

internal fun View.pad(horizontal: Int, vertical: Int) = apply {
    val h = context.dp(horizontal)
    val v = context.dp(vertical)
    setPaddingRelative(h, v, h, v)
}

internal fun <T : View> T.tap(onClick: () -> Unit): T = apply {
    background = RippleDrawable(ColorStateList.valueOf(0x22000000), background, context.box(Color.WHITE, 12).takeIf { background == null })
    minimumHeight = context.dp(48)
    setOnClickListener { onClick() }
}

internal fun Context.row(vararg children: View) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    children.forEach { addView(it) }
}

internal fun <T : View> T.params(width: Int, height: Int = -2, weight: Float = 0f, top: Int = 0, start: Int = 0): T = apply {
    layoutParams = LinearLayout.LayoutParams(width, height, weight).apply {
        topMargin = context.dp(top)
        marginStart = context.dp(start)
    }
}

internal fun Context.card(vararg children: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = box(Color.WHITE, 14, LINE)
    pad(18, 16)
    children.forEach { addView(it) }
    params(-1, top = 0)
    (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12)
}

internal fun Context.actionButton(label: String, iconId: Int, primary: Boolean, onClick: () -> Unit): View {
    val color = if (primary) Color.WHITE else BRAND
    val content = text(label, 16f, color, bold = true).icons(icon(iconId, color, 22))
    return LinearLayout(this).apply {
        gravity = Gravity.CENTER
        background = if (primary) box(BRAND, 12) else box(MINT, 12, BRAND)
        pad(8, 12)
        addView(content)
        tap(onClick)
    }
}

internal fun Context.header(start: View, end: View? = null) = row(start.params(0, weight = 1f)).apply {
    setBackgroundColor(BRAND)
    pad(18, 12)
    minimumHeight = dp(68)
    if (end != null) addView(end)
}
