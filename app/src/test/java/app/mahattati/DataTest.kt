package app.mahattati

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.mahattati.data.Fill
import app.mahattati.data.FillLog
import app.mahattati.data.FuelStats
import app.mahattati.data.GeoPoint
import app.mahattati.data.MonthStats
import app.mahattati.data.OpeningHours
import app.mahattati.data.StationRepository
import app.mahattati.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataTest {
    private val here = GeoPoint(24.7, 46.7)
    private val json = """{"elements":[
        {"type":"node","lat":24.71,"lon":46.7,"tags":{"amenity":"fuel","name":"North","name:ar":"الشمال","compressed_air":"yes"}},
        {"type":"way","center":{"lat":24.695,"lon":46.7},"tags":{"amenity":"fuel","car_wash":"no"}},
        {"type":"node","lat":24.7105,"lon":46.7,"tags":{"amenity":"place_of_worship","religion":"muslim"}}]}"""

    @Test fun nearestFirstWhenParked() {
        val s = StationRepository.parse(json, here, null)
        assertEquals(listOf("محطة وقود", "الشمال"), s.map { it.name })
        assertEquals(emptyList<String>(), s[0].services)
        assertEquals(listOf("مسجد", "هواء إطارات"), s[1].services)
        assertEquals(1112.0, s[1].distanceMeters, 2.0)
    }

    @Test fun aheadFirstWhenDriving() {
        val s = StationRepository.parse(json, here, 350.0)
        assertEquals(listOf(true, false), s.map { it.ahead })
        assertEquals("الشمال", s[0].name)
    }

    @Test fun brandsStreetsAndServices() {
        val s = StationRepository.parse("""{"elements":[
            {"lat":24.701,"lon":46.7,"tags":{"amenity":"fuel","name":"SASCO 12","opening_hours":"24/7"}},
            {"lat":24.702,"lon":46.7,"tags":{"amenity":"fuel","addr:street":"King Road"}},
            {"lat":24.7011,"lon":46.7,"tags":{"amenity":"atm"}},
            {"lat":24.7012,"lon":46.7,"tags":{"shop":"car_repair"}}]}""", here, null)
        assertEquals(listOf("ساسكو", null), s.map { it.brand })
        assertEquals("محطة وقود (King Road)", s[1].name)
        assertEquals(listOf("صراف آلي", "صيانة سيارات"), s[0].services)
        assertEquals("24/7", s[0].hours)
    }

    @Test fun openingHours() {
        fun at(hour: Int) = java.util.Calendar.getInstance()
            .apply { set(java.util.Calendar.HOUR_OF_DAY, hour) }.timeInMillis
        assertEquals(true, OpeningHours.isOpen("24/7", at(3)))
        assertEquals(false, OpeningHours.isOpen("06:00-23:00", at(3)))
        assertEquals(true, OpeningHours.isOpen("Mo-Su 06:00-02:00", at(1)))
        assertNull(OpeningHours.isOpen("Mo-Fr 06:00-12:00; Sa off", at(8)))
        assertNull(OpeningHours.isOpen(null, at(8)))
    }

    @Test fun serverTimeoutIsNotAnEmptyArea() {
        assertThrows(IOException::class.java) {
            StationRepository.parse("""{"elements":[],"remark":"runtime error: timed out"}""", here, null)
        }
    }

    @Test fun consumptionSkipsStretchesWithUnknownLitres() {
        val fills = listOf(
            Fill(1, 1, "a", 90.0, 40.0, 1000),
            Fill(2, 2, "a", 90.0, 40.0, 1500),
            Fill(3, 3, "a"),
            Fill(4, 4, "a", 90.0, 40.0, 2500),
        )
        assertEquals(8.0, FuelStats.litersPer100Km(fills)!!, 0.001)
        assertNull(FuelStats.litersPer100Km(fills.take(1)))
    }

    @Test fun logRoundTripAndOil() {
        val log = FillLog(ApplicationProvider.getApplicationContext<Application>())
        assertNull(log.oilRemaining())
        log.save(Fill(1, 1, "a"))
        log.save(Fill(1, 1, "a", 50.0, 20.5, 12_000))
        assertEquals(listOf(Fill(1, 1, "a", 50.0, 20.5, 12_000)), log.fills())
        log.oilChangedAt = 5_000
        assertEquals(3_000, log.oilRemaining())
        log.delete(1)
        assertEquals(emptyList<Fill>(), log.fills())
    }

    @Test fun monthTotals() {
        val month = FuelStats.monthStart(1_790_000_000_000)
        val fills = listOf(
            Fill(1, month - 1, "a", 10.0, 5.0, 1000),
            Fill(2, month, "a", 20.0, 9.0, 1300),
            Fill(3, month + 1, "a"),
        )
        assertEquals(MonthStats(20.0, 9.0, 300), FuelStats.month(fills, month))
        assertEquals(MonthStats(0.0, 0.0, 0), FuelStats.month(emptyList(), month))
        assertEquals(2, FuelStats.months(fills, month).size)
    }

    @Test fun carsKeepSeparateLogs() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // As written by version 0.1.1, before cars existed.
        app.getSharedPreferences("fills", 0).edit()
            .putString("list", """[{"id":1,"time":1,"station":"a","odometer":900}]""")
            .putInt("oil_at", 500).commit()
        val log = FillLog(app)
        assertEquals(1, log.fills().size)
        assertEquals(9_600, log.oilRemaining())
        val first = log.car
        log.car = log.addCar("b")
        assertEquals(emptyList<Fill>(), log.fills())
        assertNull(log.oilRemaining())
        log.save(Fill(2, 2, "x", car = log.car.id))
        log.deleteCar(log.car.id)
        assertEquals(first, log.car)
        assertEquals(listOf(1L), log.fills().map { it.id })
        log.deleteCar(first.id)
        assertEquals(1, log.cars().size)
    }

    @Test fun arabicDigits() {
        assertEquals(12.5, MainActivity.parseNumber("١٢٫٥")!!, 0.0)
        assertNull(MainActivity.parseNumber(""))
    }
}
