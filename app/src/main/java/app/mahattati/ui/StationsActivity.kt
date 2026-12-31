package app.mahattati.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import app.mahattati.R
import app.mahattati.data.LoadResult
import app.mahattati.data.OpeningHours
import app.mahattati.data.Service
import app.mahattati.data.Station
import app.mahattati.data.StationLoader
import java.util.Locale

class StationsActivity : ArabicActivity() {
    private lateinit var column: LinearLayout
    private lateinit var loader: StationLoader

    private var stations = emptyList<Station>()
    private var chip = Chip.NEAREST
    private var brand: String? = null
    private var search = ""
    private val services = mutableSetOf<String>()

    private enum class Chip { NEAREST, BRAND, SERVICES, OPEN }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val back = iconView(R.drawable.ic_arrow_right, Color.WHITE, 48, "رجوع").apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            tap { finish() }
        }
        val title = text(getString(R.string.nearby), 22f, Color.WHITE, bold = true)
        column = page(
            header(
                row(back, title.params(-2, start = 6)),
                row(
                    headerButton(R.drawable.ic_map, "عرض على الخريطة", ::openMap),
                    headerButton(R.drawable.ic_filter, "تصفية حسب الخدمات", ::chooseServices)
                        .params(-2, start = 8),
                )
            )
        )
        loader = StationLoader(this)
        if (StationLoader.hasPermission(this)) load()
        else requestPermissions(StationLoader.PERMISSIONS.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (StationLoader.hasPermission(this)) load()
        else notice("لا يمكن عرض المحطات القريبة دون إذن الموقع. فعّله من إعدادات التطبيق.")
    }

    override fun onDestroy() {
        loader.close()
        super.onDestroy()
    }

    private fun load(force: Boolean = false) {
        stations = emptyList()
        notice("جارٍ البحث عن المحطات…")
        loader.load(force) { result ->
            when (result) {
                LoadResult.NoLocation -> notice("تعذّر تحديد موقعك. تأكد من تشغيل خدمة الموقع.", true)
                LoadResult.NoNetwork -> notice("تعذّر جلب المحطات. تحقّق من اتصال الإنترنت.", true)
                is LoadResult.Ready -> show(result.stations, result.offlineSince)
            }
        }
    }

    private fun notice(message: String, retry: Boolean = false) {
        built = false
        column.removeAllViews()
        column.addView(text(message, 16f).apply { setPadding(0, 0, 0, dp(16)) })
        if (retry) column.addView(actionButton("إعادة المحاولة", R.drawable.ic_map_pin, true) { load() })
    }

    private fun headerButton(iconId: Int, label: String, onClick: () -> Unit) =
        iconView(iconId, Color.WHITE, 48, label).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = box(0x2EFFFFFF, 12)
            tap(onClick)
        }

    /** A second call updates the list in place, so typing is not interrupted. */
    internal fun show(found: List<Station>, savedAt: Long? = null) {
        val same = built && found == stations && savedAt == offlineSince
        stations = found
        offlineSince = savedAt
        if (found.isEmpty()) return notice("لا توجد محطات مسجلة ضمن 50 كم.", true)
        if (same) return
        if (built) return onFilter()
        val chips = LinearLayout(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refresh() {
            fillChips(chips, ::refresh)
            fillList(list)
        }
        onFilter = ::refresh
        column.removeAllViews()
        column.addView(searchBox { fillList(list) })
        column.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }.params(-1, top = 10))
        column.addView(list.params(-1, top = 10))
        built = true
        refresh()
    }

    private var built = false
    private var offlineSince: Long? = null
    private var onFilter: () -> Unit = {}

    private fun searchBox(onChange: () -> Unit): View {
        val input = EditText(this).apply {
            hint = "ابحث عن محطة وقود…"
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textSize = 16f
            typeface = resources.getFont(R.font.tajawal)
            setTextColor(INK)
            setHintTextColor(0xFF777B98.toInt())
            background = null
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setText(search)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    search = s.toString().trim()
                    onChange()
                }
            })
        }
        return row(
            iconView(R.drawable.ic_search, MUTED, 24),
            input.params(0, -2, 1f, start = 6),
        ).apply {
            background = box(Color.WHITE, 12, LINE)
            pad(14, 2)
            // Keeps the keyboard closed until the box is tapped.
            isFocusableInTouchMode = true
        }
    }

    private fun fillChips(row: LinearLayout, refresh: () -> Unit) {
        row.removeAllViews()
        fun add(label: String, selected: Boolean, select: () -> Unit) {
            row.addView(
                text(label, 15f, if (selected) Color.WHITE else INK).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = if (selected) box(BRAND, 24) else box(Color.WHITE, 24, LINE)
                    pad(16, 8)
                    isSelected = selected
                    tap {
                        select()
                        refresh()
                    }
                }.params(-2, start = if (row.childCount == 0) 0 else 8)
            )
        }
        add("الأقرب", chip == Chip.NEAREST) { chip = Chip.NEAREST }
        val brands = stations.mapNotNull { it.brand }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(4).map { it.key }
        brands.forEach { b ->
            add(b, chip == Chip.BRAND && brand == b) {
                chip = Chip.BRAND
                brand = b
            }
        }
        add("خدمات متوفرة", chip == Chip.SERVICES) { chip = Chip.SERVICES }
        add("مفتوح الآن", chip == Chip.OPEN) { chip = Chip.OPEN }
    }

    private fun fillList(list: LinearLayout) {
        val now = System.currentTimeMillis()
        val shown = stations.filter { s ->
            (search.isEmpty() || s.name.contains(search, true) || s.brand.orEmpty().contains(search, true)) &&
                s.services.containsAll(services) &&
                when (chip) {
                    Chip.NEAREST -> true
                    Chip.BRAND -> s.brand == brand
                    Chip.SERVICES -> s.services.isNotEmpty()
                    Chip.OPEN -> OpeningHours.isOpen(s.hours, now) == true
                }
        }.sortedBy { it.distanceMeters }
        list.removeAllViews()
        offlineSince?.let {
            list.addView(row(
                text("دون اتصال. محطات محفوظة ${age(now - it)}", 14f)
                    .icons(icon(R.drawable.ic_info, OIL, 20)).params(0, weight = 1f),
                text("تحديث", 15f, BRAND, bold = true).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    pad(12, 6)
                    tap { load(force = true) }
                },
            ).apply {
                background = box(CREAM, 12, AMBER)
                pad(14, 2)
            }.params(-1).also { v -> (v.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12) })
        }
        if (services.isNotEmpty()) {
            list.addView(text("الخدمات المطلوبة: ${services.joinToString("، ")}", 14f, BRAND).apply {
                setPadding(0, 0, 0, dp(10))
            })
        }
        if (shown.isEmpty()) {
            list.addView(text(
                if (chip == Chip.OPEN) "لا توجد محطة مسجّلة أنها مفتوحة الآن. كثير من المحطات لا تتوفر أوقات عملها."
                else "لا توجد محطات تطابق بحثك.", 16f, MUTED
            ).apply { setPadding(0, dp(8), 0, dp(16)) })
        }
        shown.take(40).forEachIndexed { i, s -> list.addView(stationCard(s, i == 0, now)) }
        list.addView(text("الوقت تقديري. بيانات المحطات © المساهمون في OpenStreetMap", 12f, MUTED))
    }

    private fun stationCard(s: Station, first: Boolean, now: Long): View {
        val words = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(s.name, 17f, bold = true))
            addView(
                text("${distance(s.distanceMeters)}  •  ${minutes(s.minutes)}", 14f, MUTED)
                    .icons(icon(R.drawable.ic_marker, BRAND, 18), gap = 6).params(-2, top = 2)
            )
            val open = OpeningHours.isOpen(s.hours, now)
            if (open != null) {
                val label = when {
                    OpeningHours.allDay(s.hours) -> "مفتوح  •  24 ساعة"
                    open -> "مفتوح الآن"
                    else -> "مغلق الآن"
                }
                addView(text(label, 13f, if (open) BRAND else ALERT).apply {
                    background = box(if (open) MINT else 0xFFFBECE7.toInt(), 6)
                    pad(8, 4)
                }.params(-2, top = 6))
            }
        }
        val services = FlowLayout(this, dp(6)).apply {
            s.services.forEach { name ->
                addView(text(name, 13f).icons(icon(serviceIcon(name), BRAND, 18), gap = 5).apply {
                    background = box(0xFFF4F5F7.toInt(), 16)
                    pad(10, 5)
                })
            }
            if (s.services.isEmpty()) addView(text("لا توجد بيانات عن الخدمات", 13f, MUTED))
        }
        val color = if (first) Color.WHITE else BRAND
        val go = text("توجيه", 15f, color, bold = true)
            .icons(icon(R.drawable.ic_navigate, color, 18), gap = 6).apply {
                background = if (first) box(BRAND, 10) else box(Color.WHITE, 10, BRAND)
                pad(14, 6)
                contentDescription = "توجيه إلى ${s.name}"
                tap { navigate(s) }
            }
        return card(
            row(badge(s), words.params(0, weight = 1f, start = 12)).apply { gravity = Gravity.TOP },
            row(services.params(0, weight = 1f), go.params(-2, start = 8)).params(-1, top = 12),
        )
    }

    private fun badge(s: Station): View {
        val size = dp(52)
        val view = if (s.brand == null) {
            iconView(R.drawable.ic_station, BRAND, 52).apply {
                setPadding(dp(13), dp(13), dp(13), dp(13))
                background = box(MINT, 26)
            }
        } else {
            text(s.brand, 12f, BRAND, bold = true).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                maxLines = 1
                background = box(Color.WHITE, 26, LINE)
                pad(4, 0)
                setAutoSizeTextTypeUniformWithConfiguration(7, 13, 1, TypedValue.COMPLEX_UNIT_DIP)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        return view.apply { layoutParams = LinearLayout.LayoutParams(size, size) }
    }

    private fun chooseServices() {
        if (stations.isEmpty()) return
        val all = Service.ALL.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("محطات فيها")
            .setMultiChoiceItems(all, BooleanArray(all.size) { all[it] in services }) { _, i, on ->
                if (on) services += all[i] else services -= all[i]
            }
            .setPositiveButton("عرض", null)
            .setNeutralButton("مسح الكل") { _, _ -> services.clear() }
            .setOnDismissListener { onFilter() }
            .show()
    }

    private fun openMap() = launch("geo:0,0?q=${Uri.encode("محطة وقود")}")

    /** Google Maps starts guiding at once; other map apps show the place. */
    private fun navigate(s: Station) {
        val at = "${s.point.lat},${s.point.lon}"
        launch("google.navigation:q=$at", "geo:$at?q=$at(${Uri.encode(s.name)})")
    }

    private fun launch(vararg links: String) {
        for (link in links) {
            try {
                return startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
            } catch (e: ActivityNotFoundException) {
                continue
            }
        }
        Toast.makeText(this, "لا يوجد تطبيق خرائط", Toast.LENGTH_LONG).show()
    }

    private fun serviceIcon(name: String) = when (name) {
        Service.MOSQUE -> R.drawable.ic_mosque
        Service.TOILET -> R.drawable.ic_toilet
        Service.SHOP -> R.drawable.ic_cart
        Service.ATM -> R.drawable.ic_atm
        Service.CAFE -> R.drawable.ic_coffee
        Service.REPAIR -> R.drawable.ic_tools
        Service.AIR -> R.drawable.ic_air
        else -> R.drawable.ic_car_wash
    }

    private fun age(ms: Long): String {
        val days = (ms / 86_400_000).toInt()
        return when (days) {
            0 -> "خلال آخر 24 ساعة"
            1 -> "قبل يوم"
            2 -> "قبل يومين"
            in 3..10 -> "قبل $days أيام"
            else -> "قبل $days يومًا"
        }
    }

    private fun minutes(n: Int) = when (n) {
        1 -> "دقيقة"
        2 -> "دقيقتان"
        in 3..10 -> "$n دقائق"
        else -> "$n دقيقة"
    }

    private fun distance(meters: Double) =
        if (meters < 1000) "${meters.toInt()} م"
        else String.format(Locale.US, "%.1f كم", meters / 1000)
}
