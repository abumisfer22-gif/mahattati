package app.mahattati.data

import java.io.File
import java.io.IOException

/** One Overpass answer: every station within [radius] metres of [center]. */
data class Area(val center: GeoPoint, val radius: Int, val time: Long, val json: String)

/** Keeps the latest areas in [dir], one file each. The file name holds all but the JSON. */
class StationCache(private val dir: File) {
    private class Entry(val file: File, val center: GeoPoint, val radius: Int, val time: Long)

    /** The area around [here] that reaches furthest past it, or null when none covers it. */
    fun find(here: GeoPoint): Area? = entries()
        .map { it to it.radius - Geo.distance(here, it.center) }
        .filter { (e, reach) -> reach >= e.radius * MIN_REACH }
        .sortedWith(compareBy({ (e, _) -> e.radius }, { (_, reach) -> -reach }))
        .firstNotNullOfOrNull { (e, _) ->
            runCatching { Area(e.center, e.radius, e.time, e.file.readText()) }.getOrNull()
        }

    fun save(area: Area) {
        dir.mkdirs()
        val temp = File(dir, "new.tmp")
        temp.writeText(area.json)
        val replaced = entries().filter {
            it.radius == area.radius && Geo.distance(it.center, area.center) < area.radius * SAME_PLACE
        }
        val name = listOf(area.center.lat, area.center.lon, area.radius, area.time).joinToString("_")
        if (!temp.renameTo(File(dir, "$name.json"))) throw IOException("cannot store area")
        replaced.filter { it.file.name != "$name.json" }.forEach { it.file.delete() }
        entries().sortedByDescending { it.time }.drop(MAX_AREAS).forEach { it.file.delete() }
    }

    private fun entries(): List<Entry> = dir.listFiles().orEmpty().mapNotNull { f ->
        val p = f.name.removeSuffix(".json").split("_")
        if (!f.name.endsWith(".json") || p.size != 4) return@mapNotNull null
        Entry(
            f,
            GeoPoint(p[0].toDoubleOrNull() ?: return@mapNotNull null, p[1].toDoubleOrNull() ?: return@mapNotNull null),
            p[2].toIntOrNull() ?: return@mapNotNull null,
            p[3].toLongOrNull() ?: return@mapNotNull null,
        )
    }

    private companion object {
        /** Near the edge of an area, the closest station may lie outside it. */
        const val MIN_REACH = 0.3
        const val SAME_PLACE = 0.25
        const val MAX_AREAS = 30
    }
}

/** Decides between saved and fresh stations. Blocking: call off the main thread. */
class StationSource(
    private val cache: StationCache,
    private val fetch: (GeoPoint) -> Area = StationRepository::fetch,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * Emits saved stations at once, then fresh ones when the saved are old.
     * With [once], saved stations are the only answer, and the refresh just updates them.
     * With [force], asks the network first.
     */
    fun load(
        here: GeoPoint, heading: Double?, force: Boolean, once: Boolean, emit: (LoadResult) -> Unit,
    ) {
        val saved = cache.find(here)?.let { area ->
            runCatching { area to StationRepository.parse(area.json, here, heading) }.getOrNull()
        }
        val age = saved?.let { clock() - it.first.time }
        val shown = saved != null && !force && (!once || age!! < MONTH_MS)
        if (shown) emit(LoadResult.Ready(saved!!.second))
        if (shown && age!! in 0 until FRESH_MS) return
        try {
            val area = fetch(here)
            val stations = StationRepository.parse(area.json, here, heading)
            if (stations.isNotEmpty()) runCatching { cache.save(area) }
            if (!shown || !once) emit(LoadResult.Ready(stations))
        } catch (e: Exception) {
            if (shown && once) return
            emit(saved?.let { LoadResult.Ready(it.second, offlineSince = it.first.time) } ?: LoadResult.NoNetwork)
        }
    }

    private companion object {
        const val FRESH_MS = 12 * 3_600_000L
        const val MONTH_MS = 30 * 24 * 3_600_000L
    }
}
