package app.mahattati

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.Row
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.mahattati.car.StationDetailScreen
import app.mahattati.car.StationListScreen
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.FuelStats
import app.mahattati.data.GeoPoint
import app.mahattati.data.LoadResult
import app.mahattati.data.Station
import app.mahattati.ui.BarChart
import app.mahattati.ui.MainActivity
import app.mahattati.ui.StationsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w360dp-h780dp-xhdpi")
class ScreensTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val car = TestCarContext.createCarContext(app)
    private val stations = (1..12).map {
        Station("محطة $it", GeoPoint(24.7, 46.7), it * 400.0, if (it % 2 == 0) listOf("مسجد", "بقالة") else emptyList(), it < 3)
    }

    @Test fun carAsksForPermission() {
        val c = ScreenController(StationListScreen(car)).moveToState(Lifecycle.State.STARTED)
        assertTrue(c.screen.onGetTemplate() is MessageTemplate)
    }

    @Test fun carListsStations() {
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        val screen = StationListScreen(car)
        ScreenController(screen).moveToState(Lifecycle.State.STARTED)
        screen.result = null
        assertTrue((screen.onGetTemplate() as PlaceListMapTemplate).isLoading)
        screen.result = LoadResult.Ready(stations)
        val items = (screen.onGetTemplate() as PlaceListMapTemplate).itemList!!.items
        assertTrue(items.size in 1..12)
        assertEquals("محطة 1", (items[0] as Row).title.toString())
        screen.result = LoadResult.Ready(emptyList())
        screen.onGetTemplate()
        screen.result = LoadResult.NoNetwork
        assertTrue(screen.onGetTemplate() is MessageTemplate)
    }

    @Test fun carDetailBuilds() {
        val screen = StationDetailScreen(car, stations[1])
        ScreenController(screen).moveToState(Lifecycle.State.STARTED)
        assertEquals(2, (screen.onGetTemplate() as PaneTemplate).pane.actions.size)
    }

    @Test fun phoneScreens() {
        val log = FillLog(app)
        snapshot(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "empty")
        val now = System.currentTimeMillis()
        log.save(Fill(1, now - 3000, "محطة الشمال", 95.5, 41.0, 52_000))
        log.save(Fill(2, now - 2000, "محطة الواحة", 88.0, 38.0, 52_480))
        log.save(Fill(3, now - 1000, "محطة الطريق"))
        log.oilChangedAt = 45_000
        snapshot(Robolectric.buildActivity(MainActivity::class.java).setup().get(), "main")
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val views = arrayListOf<View>()
        home.window.decorView.findViewsWithText(views, log.car.name, View.FIND_VIEWS_WITH_TEXT)
        views.first().performClick()
        snapshot(ShadowDialog.getLatestDialog().window!!.decorView, "cars")
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        val list = Robolectric.buildActivity(StationsActivity::class.java).setup().get()
        list.show(stations)
        snapshot(list, "stations")
    }

    @Test fun fillSheetSaves() = fillSheet("sheet")

    @Test @Config(fontScale = 1.4f) fun fillSheetLargeText() = fillSheet("sheet_large")

    private fun fillSheet(name: String) {
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        click(home.window.decorView, "إضافة تعبئة")
        val dialog = ShadowDialog.getLatestDialog()
        val root = dialog.window!!.decorView
        snapshot(root, name)
        click(root, "حفظ")
        assertTrue("an empty form stays open", dialog.isShowing)
        val inputs = find(root) { it is EditText }.map { it as EditText }
        assertNotNull(inputs[0].error)
        inputs[0].setText("50.5")
        assertNull(inputs[0].error)
        click(root, "بنزين 95  •  2.33")
        assertEquals("21.67", inputs[2].text.toString())
        click(root, "بنزين 91  •  2.18")
        assertEquals("23.17", inputs[2].text.toString())
        snapshot(root, name + "_fuel")
        inputs[1].setText("2")
        assertEquals("25.25", inputs[2].text.toString())
        inputs[2].setText("22")
        inputs[0].setText("50.5")
        assertEquals("typed litres stay", "22", inputs[2].text.toString())
        inputs[3].setText("45200")
        click(root, "حفظ")
        assertFalse(dialog.isShowing)
        val fill = FillLog(app).fills().single()
        assertEquals(listOf(50.5, 22.0, 45200), listOf(fill.cost, fill.liters, fill.odometer))

        assertEquals(2.0, FillLog(app).price!!, 0.0)
        click(home.window.decorView, fill.station)
        val edit = ShadowDialog.getLatestDialog().window!!.decorView
        snapshot(edit, name + "_edit")
        click(edit, "حذف")
        assertTrue(FillLog(app).fills().isEmpty())
    }

    @Test fun trendChart() = trend("trend")

    @Test @Config(fontScale = 1.4f) fun trendChartLargeText() = trend("trend_large")

    private fun trend(name: String) {
        val log = FillLog(app)
        val now = System.currentTimeMillis()
        listOf(210.0, 180.0, 0.0, 240.0, 1195.5, 160.0).forEachIndexed { i, cost ->
            val time = FuelStats.trend(emptyList(), now)[i].start + 1
            if (cost > 0) log.save(Fill(time, time, "محطة", cost, 40.0 + i * 3, 10_000 + i * 500))
        }
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = home.window.decorView
        val scroll = find(root) { it is ScrollView }.first() as ScrollView
        scroll.scrollTo(0, scroll.getChildAt(0).height / 3)
        snapshot(root, name)
        click(root, "الاستهلاك")
        assertTrue(find(root) { it is TextView && it.text.contains("أعلى من المعتاد") }.isNotEmpty())
        scroll.scrollTo(0, scroll.getChildAt(0).height / 3)
        snapshot(root, name + "_use")
        val chart = find(root) { it is BarChart }.single()
        chart.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, chart.width - 5f, 50f, 0))
        assertTrue(find(root) { it is TextView && it.text.toString() == "210 ريال" }.isNotEmpty())
    }

    @Test fun stationFilters() = stationFilters("filters")

    @Test @Config(fontScale = 1.4f) fun stationFiltersLargeText() = stationFilters("filters_large")

    private fun stationFilters(name: String) {
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        val at = GeoPoint(24.7, 46.7)
        val activity = Robolectric.buildActivity(StationsActivity::class.java).setup().get()
        activity.show(listOf(
            Station("ساسكو", at, 2800.0, listOf("مسجد", "تموينات", "صراف آلي"), brand = "ساسكو", hours = "24/7"),
            Station("محطة وقود (طريق الملك عبدالعزيز)", at, 3400.0, listOf("مسجد", "كافيه", "صيانة سيارات")),
            Station("الدريس الشمال", at, 3500.0, listOf("مسجد"), brand = "الدريس"),
            Station("محطة وقود", at, 9000.0, emptyList()),
        ))
        val root = activity.window.decorView
        fun count() = find(root) { it is TextView && it.text.toString() == "توجيه" }.size
        snapshot(root, name)
        assertEquals(4, count())
        click(root, "الدريس")
        assertEquals(1, count())
        click(root, "خدمات متوفرة")
        assertEquals(3, count())
        click(root, "مفتوح الآن")
        assertEquals(1, count())
        click(root, "الأقرب")
        activity.show(listOf(Station("ساسكو", at, 2800.0, listOf("مسجد"), brand = "ساسكو")), System.currentTimeMillis() - 3 * 86_400_000L)
        assertEquals(1, count())
        snapshot(root, name + "_offline")
        activity.show(listOf(Station("محطة طريق الملك", at, 2800.0, emptyList()), Station("ب", at, 900.0, emptyList())))
        assertEquals(2, count())
        (find(root) { it is EditText }.single() as EditText).setText("الملك")
        assertEquals(1, count())
        click(root, "توجيه")
        assertEquals("google.navigation:q=24.7,46.7", shadowOf(activity).nextStartedActivity.dataString)
    }

    private fun find(view: View, match: (View) -> Boolean): List<View> =
        listOf(view).filter(match) +
            ((view as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { find(g.getChildAt(it), match) } }.orEmpty())

    private fun click(root: View, label: String) {
        var target: View = find(root) { it is TextView && it.text.toString() == label }.first()
        while (!target.hasOnClickListeners()) target = target.parent as View
        target.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun snapshot(activity: Activity, name: String) = snapshot(activity.window.decorView, name)

    private fun snapshot(view: View, name: String) {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
