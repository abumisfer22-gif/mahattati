package app.mahattati.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Null amounts mean the fill was saved from the car and still needs its details. */
data class Fill(
    val id: Long,
    val time: Long,
    val station: String,
    val cost: Double? = null,
    val liters: Double? = null,
    val odometer: Int? = null,
) {
    val incomplete get() = cost == null || liters == null
}

object FuelStats {
    fun monthCost(fills: List<Fill>, now: Long): Double {
        val start = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return fills.filter { it.time in start..now }.sumOf { it.cost ?: 0.0 }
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

    fun all(): List<Fill> = synchronized(LOCK) {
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
            )
        }.sortedByDescending { it.time }
    }

    /** Adds the fill, or replaces the one with the same id. */
    fun save(fill: Fill) = synchronized(LOCK) { write(all().filter { it.id != fill.id } + fill) }

    fun delete(id: Long) = synchronized(LOCK) { write(all().filter { it.id != id }) }

    var oilChangedAt: Int
        get() = prefs.getInt("oil_at", -1)
        set(value) = prefs.edit().putInt("oil_at", value).apply()

    var oilInterval: Int
        get() = prefs.getInt("oil_every", 10_000)
        set(value) = prefs.edit().putInt("oil_every", value).apply()

    /** Kilometres until the next oil change; negative when overdue, null when not set up. */
    fun oilRemaining(): Int? {
        if (oilChangedAt < 0) return null
        val odometer = all().mapNotNull { it.odometer }.maxOrNull() ?: oilChangedAt
        return oilChangedAt + oilInterval - maxOf(odometer, oilChangedAt)
    }

    private fun write(fills: List<Fill>) {
        val array = JSONArray()
        fills.forEach { f ->
            array.put(
                JSONObject().put("id", f.id).put("time", f.time).put("station", f.station)
                    .putOpt("cost", f.cost).putOpt("liters", f.liters)
                    .putOpt("odometer", f.odometer)
            )
        }
        prefs.edit().putString("list", array.toString()).apply()
    }

    private companion object {
        val LOCK = Any()
    }
}
