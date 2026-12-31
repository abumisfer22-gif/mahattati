package app.mahattati.data

import java.util.Calendar

/** Reads the common forms of the OpenStreetMap opening_hours tag. */
object OpeningHours {
    private val DAILY = Regex("""(?:Mo-Su |Su-Sa |Sa-Fr )?(\d{1,2}):(\d{2})-(\d{1,2}):(\d{2})""")

    fun allDay(hours: String?) = hours?.trim() in setOf("24/7", "Mo-Su 00:00-24:00", "00:00-24:00")

    /** Null when the hours are missing, or too complex to tell. */
    fun isOpen(hours: String?, now: Long): Boolean? {
        if (hours == null) return null
        if (allDay(hours)) return true
        val (h1, m1, h2, m2) = DAILY.matchEntire(hours.trim())?.destructured ?: return null
        val from = h1.toInt() * 60 + m1.toInt()
        val to = h2.toInt() * 60 + m2.toInt()
        val at = Calendar.getInstance().apply { timeInMillis = now }
            .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        return if (from <= to) at in from until to else at >= from || at < to
    }
}
