package app.mahattati.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.roundToInt

/** Pump prices in Saudi Arabia, in riyals a litre. The price field can override them. */
enum class Fuel(val label: String, val price: Double) {
    OCTANE_91("بنزين 91", 2.18),
    OCTANE_95("بنزين 95", 2.33),
}

data class Car(val id: Int, val name: String)

data class MonthPoint(val start: Long, val cost: Double, val consumption: Double?)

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

    private class Stretch(val end: Long, val liters: Double, val km: Int)

    /**
     * Fuel used between odometer readings, assuming full tanks. A stretch is skipped
     * when a fill in it has no litres, since that would understate the result.
     */
    private fun stretches(fills: List<Fill>): List<Stretch> = buildList {
        var lastOdometer: Int? = null
        var liters = 0.0
        var known = true
        for (f in fills.sortedBy { it.time }) {
            if (f.liters == null) known = false else liters += f.liters
            val odometer = f.odometer ?: continue
            val previous = lastOdometer
            if (previous != null && known && odometer > previous) {
                add(Stretch(f.time, liters, odometer - previous))
            }
            lastOdometer = odometer
            liters = 0.0
            known = true
        }
    }

    private fun average(stretches: List<Stretch>): Double? =
        if (stretches.isEmpty()) null
        else stretches.sumOf { it.liters } / stretches.sumOf { it.km } * 100

    fun litersPer100Km(fills: List<Fill>): Double? = average(stretches(fills))

    /** The last [count] months, oldest first. */
    fun trend(fills: List<Fill>, now: Long, count: Int = 6): List<MonthPoint> {
        val stretches = stretches(fills)
        return (count - 1 downTo 0).map { back ->
            val start = calendar(now).apply { add(Calendar.MONTH, -back) }.timeInMillis
            MonthPoint(
                start,
                month(fills, start).cost,
                average(stretches.filter { monthStart(it.end) == start }),
            )
        }
    }

    /** How far the latest month's consumption is above the earlier ones, in percent. */
    fun rise(trend: List<MonthPoint>): Int? {
        val known = trend.mapNotNull { it.consumption }
        if (known.size < 2) return null
        val usual = known.dropLast(1).average()
        return ((known.last() / usual - 1) * 100).roundToInt()
    }

    /** From the readings of the last 90 days; null when they span under a week. */
    fun kmPerDay(fills: List<Fill>): Double? {
        val readings = fills.filter { it.odometer != null }.sortedBy { it.time }
        val last = readings.lastOrNull() ?: return null
        val first = readings.first { last.time - it.time <= 90 * DAY_MS }
        val days = (last.time - first.time) / DAY_MS.toDouble()
        val km = last.odometer!! - first.odometer!!
        return if (days >= 7 && km > 0) km / days else null
    }

    const val DAY_MS = 86_400_000L
}

class FillLog(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("fills", Context.MODE_PRIVATE)

    /** Never empty. Car 0 also owns everything saved before cars existed. */
    fun cars(): List<Car> = synchronized(LOCK) { parseCars(prefs.getString("cars", null)) }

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
            prefs.edit().remove(carKey("oil_at", id)).remove(carKey("oil_every", id))
                .remove(carKey("price", id)).remove(carKey("oil_told", id)).apply()
        }
    }

    /** The selected car's fills, newest first. */
    fun fills(): List<Fill> = car.id.let { id -> all().filter { it.car == id } }

    private fun all(): List<Fill> = synchronized(LOCK) { parseFills(prefs.getString("list", null)) }

    /** Adds the fill, or replaces the one with the same id. */
    fun save(fill: Fill) = synchronized(LOCK) { write(all().filter { it.id != fill.id } + fill) }

    fun delete(id: Long) = synchronized(LOCK) { write(all().filter { it.id != id }) }

    var oilChangedAt: Int
        get() = prefs.getInt(carKey("oil_at", car.id), -1)
        set(value) = prefs.edit().putInt(carKey("oil_at", car.id), value).apply()

    var oilInterval: Int
        get() = prefs.getInt(carKey("oil_every", car.id), 10_000)
        set(value) = prefs.edit().putInt(carKey("oil_every", car.id), value).apply()

    /** Price of a litre for the selected car. */
    var price: Double?
        get() = prefs.getString(carKey("price", car.id), null)?.toDoubleOrNull()
        set(value) = prefs.edit().putString(carKey("price", car.id), value?.toString()).apply()

    /** Kilometres until the next oil change; negative when overdue, null when not set up. */
    fun oilRemaining(id: Int = car.id): Int? {
        val changedAt = prefs.getInt(carKey("oil_at", id), -1)
        if (changedAt < 0) return null
        val odometer = all().filter { it.car == id }.mapNotNull { it.odometer }.maxOrNull() ?: changedAt
        return changedAt + prefs.getInt(carKey("oil_every", id), 10_000) - maxOf(odometer, changedAt)
    }

    /** [oilRemaining] less the distance probably driven since the last reading. */
    fun oilEstimate(id: Int, now: Long): Int? {
        val left = oilRemaining(id) ?: return null
        val fills = all().filter { it.car == id }
        val perDay = FuelStats.kmPerDay(fills) ?: return left
        val since = fills.filter { it.odometer != null }.maxOf { it.time }
        return left - (maxOf(0, now - since) / FuelStats.DAY_MS.toDouble() * perDay).roundToInt()
    }

    /** False when this oil change already had this notice. */
    fun markOilTold(id: Int, due: Boolean): Boolean {
        val setup = "${prefs.getInt(carKey("oil_at", id), -1)}+${prefs.getInt(carKey("oil_every", id), 10_000)}"
        val told = prefs.getString(carKey("oil_told", id), null)
        if (told == "$setup due" || (told == "$setup soon" && !due)) return false
        prefs.edit().putString(carKey("oil_told", id), if (due) "$setup due" else "$setup soon").apply()
        return true
    }

    /** True the first time only. */
    fun firstAskForNotices(): Boolean = !prefs.getBoolean("asked_notices", false).also {
        prefs.edit().putBoolean("asked_notices", true).apply()
    }

    fun backup(): String = synchronized(LOCK) { Backup.write(prefs.all) }

    /** Replaces everything. */
    fun restore(backup: Backup) = synchronized(LOCK) {
        val edit = prefs.edit().clear()
        backup.values.forEach { (k, v) -> if (v is Int) edit.putInt(k, v) else edit.putString(k, v as String) }
        edit.apply()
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

    private fun carKey(key: String, car: Int) = if (car == 0) key else "${key}_$car"

    companion object {
        const val OIL_SOON_KM = 500
        private val LOCK = Any()
        private const val DEFAULT_CAR = "سيارتي"

        internal fun parseCars(json: String?): List<Car> {
            val array = JSONArray(json ?: return listOf(Car(0, DEFAULT_CAR)))
            return (0 until array.length()).map { i ->
                array.getJSONObject(i).let { Car(it.getInt("id"), it.getString("name")) }
            }
        }

        internal fun parseFills(json: String?): List<Fill> {
            val array = JSONArray(json ?: "[]")
            return (0 until array.length()).map { i ->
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
    }
}
