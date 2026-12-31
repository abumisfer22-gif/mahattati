package app.mahattati.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.mahattati.R
import app.mahattati.data.Car
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.FuelStats
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ArabicActivity() {
    private lateinit var log: FillLog
    private lateinit var column: LinearLayout
    private lateinit var carChip: TextView
    private var showAll = false

    /** The chosen month, or null to follow the current one. */
    private var month: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log = FillLog(this)
        carChip = text("", 15f, BRAND).apply {
            icons(icon(R.drawable.ic_car, BRAND, 22), icon(R.drawable.ic_chevron_down, BRAND, 20))
            background = box(MINT, 10)
            pad(12, 8)
            maxLines = 1
            maxWidth = dp(190)
            ellipsize = TextUtils.TruncateAt.END
            tap { chooseCar() }
        }
        val title = text(getString(R.string.app_name), 24f, Color.WHITE, bold = true)
            .icons(icon(R.drawable.ic_pump, Color.WHITE, 28), gap = 10)
        column = page(header(title, carChip))
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val fills = log.fills()
        carChip.text = log.car.name
        carChip.contentDescription = "السيارة: ${log.car.name}. اضغط للتغيير"
        column.removeAllViews()
        column.addView(spendingCard(fills))
        column.addView(oilCard())
        column.addView(
            row(
                actionButton("إضافة تعبئة", R.drawable.ic_pump, true) { editFill(null) }
                    .params(0, -1, 1f),
                actionButton("المحطات القريبة", R.drawable.ic_map_pin, false) {
                    startActivity(Intent(this, StationsActivity::class.java))
                }.params(0, -1, 1f, start = 12),
            ).params(-1, top = 6)
        )
        column.addView(logHeader(fills.size))
        if (fills.isEmpty()) column.addView(emptyLog())
        fills.take(if (showAll) fills.size else RECENT).forEach { column.addView(fillCard(it)) }
    }

    private fun spendingCard(fills: List<Fill>): View {
        val now = System.currentTimeMillis()
        val start = month ?: FuelStats.monthStart(now)
        val current = start == FuelStats.monthStart(now)
        val stats = FuelStats.month(fills, start)
        val average = FuelStats.litersPer100Km(fills)
        val chip = text(monthName(start, false), 14f, MUTED)
            .icons(icon(R.drawable.ic_calendar, MUTED, 18), icon(R.drawable.ic_chevron_down, MUTED, 16))
            .apply {
                background = box(0xFFF3F4F8.toInt(), 8)
                pad(10, 6)
                tap { chooseMonth(fills, now) }
            }
        return card(
            row(
                text(if (current) "مصروف هذا الشهر" else "مصروف الشهر", 17f)
                    .icons(icon(R.drawable.ic_wallet, MUTED, 26), gap = 10).params(0, weight = 1f),
                chip,
            ),
            text("${number(stats.cost)} ريال", 38f, BRAND, bold = true).params(-1, top = 12),
            text("${number(stats.liters)} لتر  •  ${stats.km} كم", 16f, MUTED).params(-1, top = 2),
            text(
                average?.let { "متوسط الاستهلاك: ${number(it)} لتر لكل 100 كم" }
                    ?: "سجّل العداد في تعبئتين كاملتين لحساب الاستهلاك",
                14f, BRAND
            ).icons(icon(R.drawable.ic_info, BRAND, 20), gap = 10).apply {
                background = box(MINT, 10)
                pad(14, 12)
            }.params(-1, top = 16),
        ).apply { elevation = dp(2).toFloat() }
    }

    private fun oilCard(): View {
        val left = log.oilRemaining()
        val status = when {
            left == null -> "اضغط لضبط تذكير الصيانة"
            left < 0 -> "تجاوزت الموعد بـ ${-left} كم"
            else -> "باقي $left كم"
        }
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("تغيير الزيت", 17f, bold = true))
            addView(text(status, 15f, if (left != null && left < 500) ALERT else MUTED))
        }
        return card(
            row(
                iconView(R.drawable.ic_oil, OIL, 30),
                words.params(0, weight = 1f, start = 14),
                iconView(R.drawable.ic_chevron_left, MUTED, 22),
            )
        ).apply {
            background = box(CREAM, 14, AMBER)
            tap { editOil() }
        }
    }

    private fun logHeader(count: Int): View {
        val title = text("سجل التعبئة", 18f, bold = true)
            .icons(icon(R.drawable.ic_file_text, MUTED, 24), gap = 10).params(0, weight = 1f)
        return row(title).params(-1, top = 14).apply {
            minimumHeight = dp(56)
            if (count > RECENT) {
                addView(text(if (showAll) "عرض الأحدث" else "عرض الكل", 14f, MUTED).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    pad(8, 8)
                    tap {
                        showAll = !showAll
                        render()
                    }
                })
            }
        }
    }

    private fun emptyLog(): View {
        fun line(value: String, size: Float, color: Int, bold: Boolean = false) =
            text(value, size, color, bold).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        return card(
            iconView(R.drawable.ic_receipt_text, 0xFFC3C8D2.toInt(), 64),
            line("لا توجد تعبئات بعد", 19f, INK, true).params(-1, top = 14),
            line("اضغط على «إضافة تعبئة» لتسجيل أول عملية وقود.", 15f, INK).params(-1, top = 6),
            line("أو اضغط «عبّأت هنا» من شاشة السيارة", 13f, MUTED).params(-1, top = 6),
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = box(Color.WHITE, 14, 0xFFD5D9E0.toInt(), dashed = true)
            pad(18, 26)
        }
    }

    private fun fillCard(fill: Fill): View {
        val details = listOfNotNull(
            fill.cost?.let { "${number(it)} ريال" },
            fill.liters?.let { "${number(it)} لتر" },
            fill.odometer?.let { "العداد $it" },
        ).joinToString("  •  ")
        val views = mutableListOf<View>(
            text(fill.station, 16f, bold = true),
            text(SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(fill.time)), 13f, MUTED),
        )
        if (details.isNotEmpty()) views += text(details, 15f)
        if (fill.incomplete) views += text("اضغط لإكمال المبلغ واللترات", 14f, ALERT)
        return card(*views.toTypedArray()).tap { editFill(fill) }
    }

    private fun chooseMonth(fills: List<Fill>, now: Long) {
        val months = FuelStats.months(fills, now)
        AlertDialog.Builder(this)
            .setTitle("اختر الشهر")
            .setItems(months.map { monthName(it, true) }.toTypedArray()) { _, i ->
                month = months[i].takeIf { i > 0 }
                render()
            }
            .show()
    }

    private fun chooseCar() {
        val cars = log.cars()
        AlertDialog.Builder(this)
            .setTitle("سياراتي")
            .setSingleChoiceItems(cars.map { it.name }.toTypedArray(), cars.indexOf(log.car)) { d, i ->
                log.car = cars[i]
                changedCar()
                d.dismiss()
            }
            .setPositiveButton("إضافة سيارة") { _, _ -> editCar(null) }
            .setNegativeButton("تعديل «${log.car.name}»") { _, _ -> editCar(log.car) }
            .show()
    }

    private fun changedCar() {
        month = null
        showAll = false
        render()
    }

    private fun editCar(car: Car?) {
        val name = field("اسم السيارة", car?.name, InputType.TYPE_CLASS_TEXT)
        val dialog = form(if (car == null) "سيارة جديدة" else "تعديل السيارة", name) {
            val value = name.text.toString().trim()
            if (value.isNotEmpty()) {
                if (car == null) log.car = log.addCar(value) else log.renameCar(car.id, value)
                changedCar()
            }
        }
        if (car != null && log.cars().size > 1) {
            dialog.setNeutralButton("حذف") { _, _ -> confirmDelete(car) }
        }
        dialog.show()
    }

    private fun confirmDelete(car: Car) {
        AlertDialog.Builder(this)
            .setTitle("حذف «${car.name}»؟")
            .setMessage("سيُحذف سجل تعبئتها أيضًا، ولا يمكن استرجاعه.")
            .setPositiveButton("حذف") { _, _ ->
                log.deleteCar(car.id)
                changedCar()
            }
            .setNegativeButton("إلغاء", null)
            .show()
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
                    car = existing?.car ?: log.car.id,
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

        private const val RECENT = 3

        private fun monthName(time: Long, year: Boolean): String {
            val name = SimpleDateFormat("MMMM", Locale("ar")).format(Date(time))
            return if (year) "$name ${SimpleDateFormat("yyyy", Locale.US).format(Date(time))}" else name
        }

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
