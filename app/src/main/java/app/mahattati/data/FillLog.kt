package app.mahattati.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Car(val id: Int, val name: String)

data class MonthStats(val cost: Double, val liters: Double, val km: Int)

/** Null amounts mean the fill was saved from the car and still needs its details. */
data class Fill(
    val id: Long,
    val time: Long,
    val station: String,
    val cost: Double? = null,
    val liters: Double? = null,
    val odometer: Int? = null,
    val car: Int = 0,
) {
    val incomplete get() = cost == null || liters == null
}

object FuelStats {
    /** Midnight on the first day of the month holding [time]. */
    fun monthStart(time: Long): Long = calendar(time).timeInMillis

    /** Months that have fills, plus the current one, newest first. */
    fun months(fills: List<Fill>, now: Long): List<Long> =
        (fills.map { it.time } + now).map(::monthStart).distinct().sortedDescending()

    /** Distance runs from the last reading before the month, or else its first reading. */
    fun month(fills: List<Fill>, start: Long): MonthStats {
        val end = calendar(start).apply { add(Calendar.MONTH, 1) }.timeInMillis
        val inMonth = fills.filter { it.time in start until end }
        val readings = inMonth.mapNotNull { it.odometer }
        val before = fills.filter { it.time < start && it.odometer != null }
            .maxByOrNull { it.time }?.odometer
        val km = (readings.maxOrNull() ?: 0) - (before ?: readings.minOrNull() ?: 0)
        return MonthStats(
            cost = inMonth.sumOf { it.cost ?: 0.0 },
            liters = inMonth.sumOf { it.liters ?: 0.0 },
            km = if (readings.isEmpty()) 0 else maxOf(km, 0),
        )
    }

    private fun calendar(time: Long) = Calendar.getInstance().apply {
        timeInMillis = time
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    /**
     * Litres per 100 km, assuming full tanks. A stretch between two odometer readings
     * is skipped when a fill in it has no litres, since that would understate the result.
     */
    fun litersPer100Km(fills: List<Fill>): Double? {
        var lastOdometer: Int? = null
        var liters = 0.0
        var known = true
        var totalLiters = 0.0
        var totalKm = 0
        for (f in fills.sortedBy { it.time }) {
            if (f.liters == null) known = false else liters += f.liters
            val odometer = f.odometer ?: continue
            val previous = lastOdometer
            if (previous != null && known && odometer > previous) {
                totalLiters += liters
                totalKm += odometer - previous
            }
            lastOdometer = odometer
            liters = 0.0
            known = true
        }
        return if (totalKm > 0) totalLiters / totalKm * 100 else null
    }
}

class FillLog(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("fills", Context.MODE_PRIVATE)

    /** Never empty. Car 0 also owns everything saved before cars existed. */
    fun cars(): List<Car> = synchronized(LOCK) {
        val array = JSONArray(prefs.getString("cars", null) ?: return listOf(Car(0, DEFAULT_CAR)))
        (0 until array.length()).map { i ->
            array.getJSONObject(i).let { Car(it.getInt("id"), it.getString("name")) }
        }
    }

    var car: Car
        get() = cars().let { all -> all.find { it.id == prefs.getInt("car", 0) } ?: all.first() }
        set(value) = prefs.edit().putInt("car", value.id).apply()

    fun addCar(name: String): Car = synchronized(LOCK) {
        val id = prefs.getInt("next_car", 1)
        prefs.edit().putInt("next_car", id + 1).apply()
        Car(id, name).also { writeCars(cars() + it) }
    }

    fun renameCar(id: Int, name: String) = synchronized(LOCK) {
        writeCars(cars().map { if (it.id == id) it.copy(name = name) else it })
    }

    /** Deletes the car with its fills. The last car stays. */
    fun deleteCar(id: Int) = synchronized(LOCK) {
        if (cars().size > 1) {
            writeCars(cars().filter { it.id != id })
            write(all().filter { it.car != id })
            prefs.edit().remove(oilKey("oil_at", id)).remove(oilKey("oil_every", id)).apply()
        }
    }

    /** The selected car's fills, newest first. */
    fun fills(): List<Fill> = car.id.let { id -> all().filter { it.car == id } }

    private fun all(): List<Fill> = synchronized(LOCK) {
        val array = JSONArray(prefs.getString("list", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Fill(
                id = o.getLong("id"),
                time = o.getLong("time"),
                station = o.getString("station"),
                cost = if (o.has("cost")) o.getDouble("cost") else null,
                liters = if (o.has("liters")) o.getDouble("liters") else null,
                odometer = if (o.has("odometer")) o.getInt("odometer") else null,
                car = o.optInt("car", 0),
            )
        }.sortedByDescending { it.time }
    }

    /** Adds the fill, or replaces the one with the same id. */
    fun save(fill: Fill) = synchronized(LOCK) { write(all().filter { it.id != fill.id } + fill) }

    fun delete(id: Long) = synchronized(LOCK) { write(all().filter { it.id != id }) }

    var oilChangedAt: Int
        get() = prefs.getInt(oilKey("oil_at", car.id), -1)
        set(value) = prefs.edit().putInt(oilKey("oil_at", car.id), value).apply()

    var oilInterval: Int
        get() = prefs.getInt(oilKey("oil_every", car.id), 10_000)
        set(value) = prefs.edit().putInt(oilKey("oil_every", car.id), value).apply()

    /** Kilometres until the next oil change; negative when overdue, null when not set up. */
    fun oilRemaining(): Int? {
        if (oilChangedAt < 0) return null
        val odometer = fills().mapNotNull { it.odometer }.maxOrNull() ?: oilChangedAt
        return oilChangedAt + oilInterval - maxOf(odometer, oilChangedAt)
    }

    private fun write(fills: List<Fill>) {
        val array = JSONArray()
        fills.forEach { f ->
            array.put(
                JSONObject().put("id", f.id).put("time", f.time).put("station", f.station)
                    .putOpt("cost", f.cost).putOpt("liters", f.liters)
                    .putOpt("odometer", f.odometer).put("car", f.car)
            )
        }
        prefs.edit().putString("list", array.toString()).apply()
    }

    private fun writeCars(cars: List<Car>) {
        val array = JSONArray()
        cars.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name)) }
        prefs.edit().putString("cars", array.toString()).apply()
    }

    private fun oilKey(key: String, car: Int) = if (car == 0) key else "${key}_$car"

    private companion object {
        val LOCK = Any()
        const val DEFAULT_CAR = "سيارتي"
    }
}
