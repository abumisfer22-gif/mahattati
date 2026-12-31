package app.mahattati.car

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.Station

class StationDetailScreen(
    carContext: CarContext,
    private val station: Station,
) : Screen(carContext) {
    private var saved = false

    override fun onGetTemplate(): Template {
        val services = station.services.joinToString("، ").ifEmpty { "لا توجد بيانات مسجلة" }
        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle("المسافة").addText(distanceText(station)).build())
            .addRow(Row.Builder().setTitle("الخدمات").addText(services).build())
            .addAction(Action.Builder().setTitle("اذهب").setOnClickListener(::navigate).build())
            .addAction(
                Action.Builder().setTitle(if (saved) "تم الحفظ" else "عبّأت هنا")
                    .setOnClickListener(::saveFill).build()
            )
            .build()
        return PaneTemplate.Builder(pane)
            .setTitle(station.name)
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun navigate() {
        val uri = Uri.parse("geo:${station.point.lat},${station.point.lon}")
        try {
            carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, uri))
        } catch (e: HostException) {
            CarToast.makeText(carContext, "لا يوجد تطبيق ملاحة", CarToast.LENGTH_LONG).show()
        }
    }

    private fun saveFill() {
        if (saved) return
        val now = System.currentTimeMillis()
        val log = FillLog(carContext)
        log.save(Fill(id = now, time = now, station = station.name, car = log.car.id))
        saved = true
        CarToast.makeText(carContext, "حُفظت. أكمل المبلغ من الجوال لاحقًا", CarToast.LENGTH_LONG)
            .show()
        invalidate()
    }
}
