package app.mahattati.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.mahattati.OilReminder
import app.mahattati.data.Backup
import app.mahattati.R
import app.mahattati.data.Car
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.Fuel
import app.mahattati.data.FuelStats
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ArabicActivity() {
    private lateinit var log: FillLog
    private lateinit var column: LinearLayout
    private lateinit var carChip: TextView
    private var showAll = false
    private var showUse = false

    /** The chosen month, or null to follow the current one. */
    private var month: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log = FillLog(this)
        carChip = text("", 15f, BRAND, bold = true).apply {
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
        OilReminder.schedule(this)
        if (log.cars().any { log.oilRemaining(it.id) != null } && log.firstAskForNotices()) askForNotices()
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
        if (fills.any { it.cost != null }) column.addView(trendCard(fills))
        column.addView(logHeader(fills.size))
        if (fills.isEmpty()) column.addView(emptyLog())
        fills.take(if (showAll) fills.size else RECENT).forEach { column.addView(fillCard(it)) }
        column.addView(
            text("النسخة الاحتياطية", 15f, MUTED).icons(icon(R.drawable.ic_backup, MUTED, 20)).apply {
                pad(12, 8)
                tap { chooseBackup() }
            }.params(-2, top = 6)
        )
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

    private fun trendCard(fills: List<Fill>): View {
        val now = System.currentTimeMillis()
        val trend = FuelStats.trend(fills, now)
        val shown = month ?: FuelStats.monthStart(now)
        val bars = trend.map { p ->
            if (showUse) BarChart.Bar(monthName(p.start, false), p.consumption, p.consumption?.let { number1(it) }.orEmpty())
            else BarChart.Bar(monthName(p.start, false), p.cost, number1(p.cost))
        }
        fun choice(label: String, use: Boolean) =
            text(label, 14f, if (showUse == use) Color.WHITE else MUTED).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = if (showUse == use) box(BRAND, 20) else box(Color.WHITE, 20, LINE)
                isSelected = showUse == use
                pad(14, 4)
                tap {
                    showUse = use
                    render()
                }
            }
        val rise = FuelStats.rise(trend)
        val note = when {
            !showUse -> null
            trend.all { it.consumption == null } -> "سجّل اللترات والعداد في كل تعبئة ليظهر الاستهلاك هنا"
            rise != null && rise >= 15 -> "الاستهلاك أعلى من المعتاد بنسبة $rise%. افحص ضغط الإطارات وفلتر الهواء."
            else -> null
        }
        return card(
            text("آخر 6 أشهر", 17f).icons(icon(R.drawable.ic_chart, MUTED, 24), gap = 10),
            row(choice("المصروف", false), choice("الاستهلاك", true).params(-2, start = 8)).params(-1, top = 8),
            text(if (showUse) "لتر لكل 100 كم" else "ريال", 13f, MUTED).params(-1, top = 8),
            BarChart(this, bars, trend.indexOfFirst { it.start == shown }) { i ->
                month = trend[i].start.takeIf { it != FuelStats.monthStart(now) }
                render()
            }.params(-1),
        ).apply {
            if (note != null) addView(text(note, 14f, if (rise != null && rise >= 15) ALERT else MUTED).params(-1, top = 8))
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(12)
        }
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
            addView(text(status, 15f, if (left != null && left <= FillLog.OIL_SOON_KM) ALERT else MUTED))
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
        val name = Field(this, "اسم السيارة", "مثال: كامري", R.drawable.ic_car, car?.name, InputType.TYPE_CLASS_TEXT)
        Sheet(
            this, if (car == null) "سيارة جديدة" else "تعديل السيارة", R.drawable.ic_car, listOf(name),
            onDelete = if (car != null && log.cars().size > 1) ({ confirmDelete(car) }) else null,
        ) {
            if (name.value.isEmpty()) return@Sheet name.reject("اكتب اسم السيارة")
            if (car == null) log.car = log.addCar(name.value) else log.renameCar(car.id, name.value)
            changedCar()
            true
        }.show()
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
        val cost = Field(this, "المبلغ (ريال)", "0.00 ريال", R.drawable.ic_banknote, existing?.cost?.let(::number), DECIMAL)
        val liters = Field(this, "كمية الوقود (اللترات)", "0.00 لتر", R.drawable.ic_droplet, existing?.liters?.let(::number), DECIMAL)
        val odometer = Field(this, "قراءة العداد - اختياري (كم)", "مثال: 45200 كم", R.drawable.ic_gauge, existing?.odometer?.toString(), InputType.TYPE_CLASS_NUMBER)
        val now = System.currentTimeMillis()
        // Only useful while the litres are still unknown.
        val price = if (existing?.liters == null) {
            Field(this, "سعر اللتر (ريال)", "يُحفظ للمرات القادمة", R.drawable.ic_tag, log.price?.let(::number), DECIMAL)
        } else null
        if (price != null) {
            var filled = ""
            fun fill() {
                if (liters.value != filled) return // Typed by hand.
                val paid = parseNumber(cost.value)
                val each = parseNumber(price.value)?.takeIf { it > 0 }
                filled = if (paid != null && each != null) number(paid / each) else ""
                liters.input.setText(filled)
            }
            cost.onChange(::fill)
            price.onChange(::fill)
            fill()
        }
        Sheet(
            this, if (existing == null) "تعبئة جديدة" else "تعديل التعبئة", R.drawable.ic_nozzle,
            listOfNotNull(cost, price?.let(::fuelChoice), price, liters, odometer),
            subtitle = existing?.station,
            onDelete = existing?.let {
                {
                    log.delete(it.id)
                    render()
                }
            },
        ) {
            val fill = (existing ?: Fill(now, now, "محطة وقود", car = log.car.id)).copy(
                cost = parseNumber(cost.value),
                liters = parseNumber(liters.value),
                odometer = parseNumber(odometer.value)?.toInt(),
            )
            if (fill.cost == null && fill.liters == null && fill.odometer == null) {
                return@Sheet cost.reject("اكتب المبلغ أو اللترات")
            }
            log.save(fill)
            if (price != null) log.price = parseNumber(price.value)?.takeIf { it > 0 }
            render()
            true
        }.show()
    }

    /** Buttons that fill in the [price]; the one matching it is highlighted. */
    private fun fuelChoice(price: Field): View {
        val buttons = Fuel.entries.map { fuel ->
            fuel to text("${fuel.label}  •  ${number(fuel.price)}", 15f).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                tap { price.input.setText(number(fuel.price)) }
            }
        }
        fun mark() = buttons.forEach { (fuel, button) ->
            val on = parseNumber(price.value) == fuel.price
            button.isSelected = on
            button.setTextColor(if (on) Color.WHITE else INK)
            button.background = if (on) box(BRAND, 12) else box(Color.WHITE, 12, LINE)
            button.pad(8, 8)
        }
        price.onChange(::mark)
        mark()
        return row(
            buttons[0].second.params(0, -1, 1f),
            buttons[1].second.params(0, -1, 1f, start = 10),
        )
    }

    private fun editOil() {
        val at = Field(this, "العداد عند آخر تغيير (كم)", "مثال: 45200 كم", R.drawable.ic_gauge, log.oilChangedAt.takeIf { it >= 0 }?.toString(), InputType.TYPE_CLASS_NUMBER)
        val every = Field(this, "التغيير كل (كم)", "مثال: 10000 كم", R.drawable.ic_oil, log.oilInterval.toString(), InputType.TYPE_CLASS_NUMBER)
        Sheet(this, "تذكير تغيير الزيت", R.drawable.ic_oil, listOf(at, every)) {
            val reading = parseNumber(at.value) ?: return@Sheet at.reject("اكتب قراءة العداد")
            val interval = parseNumber(every.value)?.takeIf { it > 0 }
                ?: return@Sheet every.reject("اكتب عدد الكيلومترات")
            log.oilChangedAt = reading.toInt()
            log.oilInterval = interval.toInt()
            askForNotices()
            render()
            true
        }.show()
    }

    private fun askForNotices() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(POST_NOTIFICATIONS) != PERMISSION_GRANTED) {
            requestPermissions(arrayOf(POST_NOTIFICATIONS), 1)
        }
    }

    private fun chooseBackup() {
        AlertDialog.Builder(this)
            .setTitle("النسخة الاحتياطية")
            .setItems(arrayOf("حفظ السجل في ملف", "استعادة السجل من ملف")) { _, i ->
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val intent = if (i == 0) {
                    Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "mahattati-$day.json")
                } else {
                    Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                }
                try {
                    startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), if (i == 0) SAVE else OPEN)
                } catch (e: ActivityNotFoundException) {
                    toast("لا يوجد تطبيق لإدارة الملفات")
                }
            }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        if (request == SAVE) saveBackup(uri) else if (request == OPEN) openBackup(uri)
    }

    private fun saveBackup(uri: Uri) {
        val saved = runCatching {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(log.backup().toByteArray()) }
        }.isSuccess
        toast(if (saved) "حُفظت النسخة الاحتياطية" else "تعذّر حفظ الملف")
    }

    private fun openBackup(uri: Uri) {
        val backup = runCatching {
            contentResolver.openInputStream(uri)!!.use { input ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    bytes.write(buffer, 0, n)
                    require(bytes.size() < 10_000_000)
                }
                Backup.read(bytes.toString("UTF-8"))
            }
        }.getOrNull() ?: return toast("هذا الملف ليس نسخة احتياطية من محطتي")
        AlertDialog.Builder(this)
            .setTitle("استعادة النسخة؟")
            .setMessage("عدد التعبئات في الملف: ${backup.fillCount}. ستحل محل كل السيارات والتعبئات الموجودة الآن.")
            .setPositiveButton("استعادة") { _, _ ->
                log.restore(backup)
                changedCar()
                toast("تمت الاستعادة")
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    companion object {
        private const val SAVE = 1
        private const val OPEN = 2
        private const val DECIMAL = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

        private const val RECENT = 3

        private fun monthName(time: Long, year: Boolean): String {
            val name = SimpleDateFormat("MMMM", Locale("ar")).format(Date(time))
            return if (year) "$name ${SimpleDateFormat("yyyy", Locale.US).format(Date(time))}" else name
        }

        private fun number1(value: Double): String =
            String.format(Locale.US, if (value >= 100) "%.0f" else "%.1f", value).removeSuffix(".0")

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
