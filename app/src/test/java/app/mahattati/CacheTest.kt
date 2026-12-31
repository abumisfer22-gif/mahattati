package app.mahattati

import app.mahattati.data.Area
import app.mahattati.data.GeoPoint
import app.mahattati.data.LoadResult
import app.mahattati.data.StationCache
import app.mahattati.data.StationSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val here = GeoPoint(24.7, 46.7)
    private val hour = 3_600_000L
    private var now = 1_000 * hour
    private var online = true
    private var name = "old"
    private var requests = 0
    private lateinit var cache: StationCache
    private lateinit var source: StationSource

    @Before fun setUp() {
        cache = StationCache(File(folder.root, "stations"))
        source = StationSource(cache, { p ->
            requests++
            if (!online) throw IOException("offline")
            Area(p, 5_000, now, json(name))
        }, { now })
    }

    private fun json(name: String) =
        """{"elements":[{"lat":24.71,"lon":46.7,"tags":{"amenity":"fuel","name":"$name"}}]}"""

    /** Each answer as the station name, with a star when offline. */
    private fun load(force: Boolean = false, once: Boolean = false, at: GeoPoint = here): List<String> {
        val out = mutableListOf<String>()
        source.load(at, null, force, once) { r ->
            out += when (r) {
                is LoadResult.Ready -> r.stations.single().name + if (r.offlineSince != null) "*" else ""
                else -> "none"
            }
        }
        return out
    }

    @Test fun offlineWithNothingSaved() {
        online = false
        assertEquals(listOf("none"), load())
    }

    @Test fun recentAreaNeedsNoRequest() {
        assertEquals(listOf("old"), load())
        now += hour
        assertEquals(listOf("old"), load())
        assertEquals(1, requests)
        name = "new"
        assertEquals(listOf("new"), load(force = true))
    }

    @Test fun oldAreaShowsThenRefreshes() {
        load()
        now += 24 * hour
        name = "new"
        assertEquals(listOf("old", "new"), load())
        now += 24 * hour
        online = false
        assertEquals(listOf("new", "new*"), load())
        assertEquals(listOf("new*"), load(force = true))
    }

    @Test fun carGetsOneAnswer() {
        load()
        now += 24 * hour
        name = "new"
        assertEquals(listOf("old"), load(once = true))
        assertEquals(listOf("new"), load(once = true))
        now += 40 * 24 * hour
        online = false
        assertEquals(listOf("new*"), load(once = true))
    }

    @Test fun farFromSavedArea() {
        load()
        online = false
        assertEquals(listOf("old"), load(at = GeoPoint(24.72, 46.7)))
        assertEquals(listOf("none"), load(at = GeoPoint(24.74, 46.7)))
    }

    @Test fun keepsLimitedFiles() {
        repeat(40) { cache.save(Area(GeoPoint(20.0 + it, 40.0), 5_000, it.toLong(), "{}")) }
        assertEquals(30, File(folder.root, "stations").list()!!.size)
        assertNull(cache.find(GeoPoint(20.0, 40.0)))
        cache.save(Area(GeoPoint(59.001, 40.0), 5_000, 99, "{}"))
        assertEquals(30, File(folder.root, "stations").list()!!.size)
        assertEquals(99L, cache.find(GeoPoint(59.0, 40.0))!!.time)
    }
}
