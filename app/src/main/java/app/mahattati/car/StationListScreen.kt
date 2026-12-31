package app.mahattati.car

import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.mahattati.data.LoadResult
import app.mahattati.data.Station
import app.mahattati.data.StationLoader

class StationListScreen(carContext: CarContext) : Screen(carContext) {
    private val loader = StationLoader(carContext)
    internal var result: LoadResult? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                if (StationLoader.hasPermission(carContext)) reload(force = false)
            }

            override fun onDestroy(owner: LifecycleOwner) = loader.close()
        })
    }

    /** Once only: the car allows few list changes in a row. */
    private fun reload(force: Boolean) {
        result = null
        invalidate()
        loader.load(force, once = true) {
            result = it
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        if (!StationLoader.hasPermission(carContext)) return permissionTemplate()
        return when (val r = result) {
            null -> mapTemplate().setLoading(true).build()
            is LoadResult.Ready -> mapTemplate().setItemList(items(r.stations)).build()
            LoadResult.NoLocation ->
                message("تعذّر تحديد موقعك. تأكد من تشغيل خدمة الموقع في الجوال.", retry())
            LoadResult.NoNetwork ->
                message("تعذّر جلب المحطات. تحقّق من اتصال الإنترنت.", retry())
        }
    }

    private fun mapTemplate() = PlaceListMapTemplate.Builder()
        .setTitle(if ((result as? LoadResult.Ready)?.offlineSince != null) "محطات محفوظة (دون اتصال)" else "المحطات القريبة")
        .setHeaderAction(Action.APP_ICON)
        .setCurrentLocationEnabled(true)
        .setActionStrip(
            ActionStrip.Builder()
                .addAction(Action.Builder().setTitle("تحديث").setOnClickListener { reload(force = true) }.build())
                .build()
        )

    private fun items(stations: List<Station>): ItemList {
        val limit = carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
        val list = ItemList.Builder().setNoItemsMessage("لا توجد محطات مسجلة ضمن 50 كم")
        stations.take(limit).forEach { list.addItem(row(it)) }
        return list.build()
    }

    private fun row(station: Station): Row {
        val row = Row.Builder()
            .setTitle(station.name)
            .addText(distanceText(station))
            .setOnClickListener {
                screenManager.push(StationDetailScreen(carContext, station))
            }
            .setMetadata(
                Metadata.Builder().setPlace(
                    Place.Builder(CarLocation.create(station.point.lat, station.point.lon))
                        .setMarker(PlaceMarker.Builder().build())
                        .build()
                ).build()
            )
        if (station.services.isNotEmpty()) row.addText(station.services.joinToString("، "))
        return row.build()
    }

    private fun permissionTemplate(): Template = message(
        "نحتاج إذن الموقع لعرض المحطات القريبة منك.",
        Action.Builder()
            .setTitle("السماح من الجوال")
            .setOnClickListener(ParkedOnlyOnClickListener.create {
                carContext.requestPermissions(StationLoader.PERMISSIONS) { granted, _ ->
                    if (granted.isNotEmpty()) reload(force = false)
                }
            })
            .build()
    )

    private fun retry() =
        Action.Builder().setTitle("إعادة المحاولة").setOnClickListener { reload(force = true) }.build()

    private fun message(text: String, action: Action): Template = MessageTemplate.Builder(text)
        .setTitle("محطتي")
        .setHeaderAction(Action.APP_ICON)
        .addAction(action)
        .build()
}

/** The host draws the distance itself, in place of the span. */
internal fun distanceText(station: Station): CharSequence {
    val distance = if (station.distanceMeters < 1000) {
        Distance.create(station.distanceMeters, Distance.UNIT_METERS)
    } else {
        Distance.create(station.distanceMeters / 1000, Distance.UNIT_KILOMETERS_P1)
    }
    val suffix = if (station.ahead) " · أمامك" else ""
    return SpannableString(" $suffix").apply {
        setSpan(DistanceSpan.create(distance), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    }
}
