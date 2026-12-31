package app.mahattati.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import app.mahattati.R
import app.mahattati.data.LoadResult
import app.mahattati.data.Station
import app.mahattati.data.StationLoader
import java.util.Locale

class StationsActivity : ArabicActivity() {
    private lateinit var column: LinearLayout
    private lateinit var loader: StationLoader

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val back = iconView(R.drawable.ic_arrow_right, Color.WHITE, 48, "رجوع").apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            tap { finish() }
        }
        val title = text(getString(R.string.nearby), 22f, Color.WHITE, bold = true)
        column = page(header(row(back, title.params(-2, start = 6))))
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

    private fun load() {
        notice("جارٍ البحث عن المحطات…")
        loader.load { result ->
            when (result) {
                LoadResult.NoLocation -> notice("تعذّر تحديد موقعك. تأكد من تشغيل خدمة الموقع.", true)
                LoadResult.NoNetwork -> notice("تعذّر جلب المحطات. تحقّق من اتصال الإنترنت.", true)
                is LoadResult.Ready -> show(result.stations)
            }
        }
    }

    private fun notice(message: String, retry: Boolean = false) {
        column.removeAllViews()
        column.addView(text(message, 16f).apply { setPadding(0, 0, 0, dp(16)) })
        if (retry) column.addView(actionButton("إعادة المحاولة", R.drawable.ic_map_pin, true) { load() })
    }

    internal fun show(stations: List<Station>) {
        if (stations.isEmpty()) return notice("لا توجد محطات مسجلة ضمن 50 كم.", true)
        column.removeAllViews()
        stations.take(40).forEach { s ->
            column.addView(
                card(
                    text(s.name, 16f, bold = true),
                    text(distance(s.distanceMeters), 14f, MUTED),
                    text(s.services.joinToString(" · ").ifEmpty { "لا توجد بيانات عن الخدمات" }, 14f),
                ).tap { open(s) }
            )
        }
        column.addView(text("بيانات المحطات © المساهمون في OpenStreetMap", 12f, MUTED))
    }

    private fun open(s: Station) {
        val at = "${s.point.lat},${s.point.lon}"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(s.name)})")))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "لا يوجد تطبيق خرائط", Toast.LENGTH_LONG).show()
        }
    }

    private fun distance(meters: Double) =
        if (meters < 1000) "${meters.toInt()} م"
        else String.format(Locale.US, "%.1f كم", meters / 1000)
}
