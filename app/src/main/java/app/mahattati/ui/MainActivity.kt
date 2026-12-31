package app.mahattati.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.FuelStats
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var log: FillLog
    private lateinit var column: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log = FillLog(this)
        column = column()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val fills = log.all()
        val average = FuelStats.litersPer100Km(fills)
        column.removeAllViews()
        column.addView(
            card(
                text("مصروف هذا الشهر", 14f, MUTED),
                text("${number(FuelStats.monthCost(fills, System.currentTimeMillis()))} ريال", 30f, bold = true),
                text(
                    average?.let { "متوسط الاستهلاك: ${number(it)} لتر لكل 100 كم" }
                        ?: "سجّل العداد في تعبئتين كاملتين لحساب الاستهلاك",
                    14f, MUTED
                ),
            )
        )
        column.addView(oilCard())
        column.addView(primaryButton("المحطات القريبة") {
            startActivity(Intent(this, StationsActivity::class.java))
        })
        column.addView(primaryButton("إضافة تعبئة") { editFill(null) })
        column.addView(text("سجل التعبئة", 18f, bold = true).apply {
            setPadding(0, dp(10), 0, dp(10))
        })
        if (fills.isEmpty()) {
            column.addView(text("لا توجد تعبئات بعد. اضغط «عبّأت هنا» في شاشة السيارة أو أضفها من هنا.", 15f, MUTED))
        }
        fills.forEach { column.addView(fillCard(it)) }
    }

    private fun oilCard(): View {
        val left = log.oilRemaining()
        val status = when {
            left == null -> "اضغط لضبط التذكير"
            left < 0 -> "تجاوزت الموعد بـ ${-left} كم"
            else -> "باقي $left كم"
        }
        return card(
            text("تغيير الزيت", 14f, MUTED),
            text(status, 18f, if (left != null && left < 500) ALERT else INK, bold = true),
        ) { editOil() }
    }

    private fun fillCard(fill: Fill): View {
        val details = listOfNotNull(
            fill.cost?.let { "${number(it)} ريال" },
            fill.liters?.let { "${number(it)} لتر" },
            fill.odometer?.let { "العداد $it" },
        ).joinToString(" · ")
        val views = mutableListOf<View>(
            text(fill.station, 16f, bold = true),
            text(SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(fill.time)), 13f, MUTED),
        )
        if (details.isNotEmpty()) views += text(details, 15f)
        if (fill.incomplete) views += text("اضغط لإكمال المبلغ واللترات", 14f, ALERT)
        return card(*views.toTypedArray()) { editFill(fill) }
    }

    private fun editFill(existing: Fill?) {
        val station = field("المحطة", existing?.station, InputType.TYPE_CLASS_TEXT)
        val cost = field("المبلغ بالريال", existing?.cost?.let(::number), DECIMAL)
        val liters = field("اللترات", existing?.liters?.let(::number), DECIMAL)
        val odometer = field("قراءة العداد (اختياري)", existing?.odometer?.toString(), InputType.TYPE_CLASS_NUMBER)
        val now = System.currentTimeMillis()
        val dialog = form(if (existing == null) "تعبئة جديدة" else "تعديل التعبئة", station, cost, liters, odometer) {
            log.save(
                Fill(
                    id = existing?.id ?: now,
                    time = existing?.time ?: now,
                    station = station.text.toString().trim().ifEmpty { "محطة وقود" },
                    cost = parseNumber(cost.text.toString()),
                    liters = parseNumber(liters.text.toString()),
                    odometer = parseNumber(odometer.text.toString())?.toInt(),
                )
            )
        }
        if (existing != null) {
            dialog.setNeutralButton("حذف") { _, _ ->
                log.delete(existing.id)
                render()
            }
        }
        dialog.show()
    }

    private fun editOil() {
        val at = field("العداد عند آخر تغيير", log.oilChangedAt.takeIf { it >= 0 }?.toString(), InputType.TYPE_CLASS_NUMBER)
        val every = field("التغيير كل (كم)", log.oilInterval.toString(), InputType.TYPE_CLASS_NUMBER)
        form("تذكير تغيير الزيت", at, every) {
            parseNumber(at.text.toString())?.let { log.oilChangedAt = it.toInt() }
            parseNumber(every.text.toString())?.takeIf { it > 0 }?.let { log.oilInterval = it.toInt() }
        }.show()
    }

    private fun form(title: String, vararg fields: EditText, onSave: () -> Unit) =
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(20), dp(8), dp(20), 0)
                fields.forEach { addView(it) }
            })
            .setPositiveButton("حفظ") { _, _ ->
                onSave()
                render()
            }
            .setNegativeButton("إلغاء", null)

    private fun field(label: String, value: String?, type: Int) = EditText(this).apply {
        hint = label
        inputType = type
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        setText(value.orEmpty())
    }

    companion object {
        private const val DECIMAL = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

        fun number(value: Double): String =
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

        /** Accepts Arabic digits and decimal separators too. */
        fun parseNumber(raw: String): Double? = raw.trim().map { c ->
            when {
                c.isDigit() -> '0' + Character.getNumericValue(c)
                c == '٫' || c == ',' -> '.'
                else -> c
            }
        }.joinToString("").toDoubleOrNull()?.takeIf { it >= 0 }
    }
}
