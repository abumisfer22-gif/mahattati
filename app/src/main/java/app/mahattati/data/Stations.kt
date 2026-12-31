package app.mahattati.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

data class Station(
    val name: String,
    val point: GeoPoint,
    val distanceMeters: Double,
    val services: List<String>,
    val ahead: Boolean = false,
)

object Geo {
    fun distance(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * 6_371_000 * asin(sqrt(h))
    }

    fun bearing(a: GeoPoint, b: GeoPoint): Double {
        val la = Math.toRadians(a.lat)
        val lb = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val deg = Math.toDegrees(
            atan2(sin(dLon) * cos(lb), cos(la) * sin(lb) - sin(la) * cos(lb) * cos(dLon))
        )
        return (deg + 360) % 360
    }

    fun isAhead(from: GeoPoint, heading: Double, to: GeoPoint): Boolean {
        val diff = abs(bearing(from, to) - heading) % 360
        return minOf(diff, 360 - diff) <= 60
    }
}

/** Fuel stations from OpenStreetMap, through the public Overpass API. */
object StationRepository {
    private const val ENDPOINT = "https://overpass-api.de/api/interpreter"
    private const val SERVICE_RADIUS = 150
    private const val ENOUGH = 6

    /** Blocking: call off the main thread. [heading] is null when the car is not moving. */
    @Throws(IOException::class)
    fun nearby(here: GeoPoint, heading: Double?): List<Station> {
        var found = emptyList<Station>()
        for (radius in listOf(5_000, 20_000, 50_000)) {
            found = parse(post(query(here, radius)), here, heading)
            if (found.size >= ENOUGH) break
        }
        return found
    }

    fun query(here: GeoPoint, radius: Int): String {
        val near = "(around.s:$SERVICE_RADIUS)"
        return "[out:json][timeout:20];" +
            "nwr[\"amenity\"=\"fuel\"](around:$radius,${here.lat},${here.lon})->.s;" +
            "(.s;" +
            "nwr[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"]$near;" +
            "nwr[\"amenity\"=\"toilets\"]$near;" +
            "nwr[\"shop\"~\"^(convenience|supermarket)$\"]$near;" +
            ");out center;"
    }

    fun parse(json: String, here: GeoPoint, heading: Double?): List<Station> {
        val root = JSONObject(json)
        val elements = root.getJSONArray("elements")
        // Overpass reports a timeout with HTTP 200 and a remark.
        if (elements.length() == 0 && root.optString("remark").contains("error")) {
            throw IOException(root.getString("remark"))
        }
        val items = (0 until elements.length()).mapNotNull { i ->
            val e = elements.getJSONObject(i)
            val pos = e.optJSONObject("center") ?: e
            if (!pos.has("lat")) return@mapNotNull null
            GeoPoint(pos.getDouble("lat"), pos.getDouble("lon")) to
                (e.optJSONObject("tags") ?: JSONObject())
        }
        val (stations, extras) = items.partition { it.second.optString("amenity") == "fuel" }
        return stations.map { (point, tags) ->
            val around = extras.filter { Geo.distance(it.first, point) <= SERVICE_RADIUS * 2 }
                .map { it.second }
            Station(
                name = listOf("name:ar", "name", "brand:ar", "brand", "operator")
                    .map { tags.optString(it) }.firstOrNull { it.isNotBlank() } ?: "محطة وقود",
                point = point,
                distanceMeters = Geo.distance(here, point),
                services = services(tags, around),
                ahead = heading != null && Geo.isAhead(here, heading, point),
            )
        }.sortedWith(compareByDescending<Station> { it.ahead }.thenBy { it.distanceMeters })
    }

    private fun services(tags: JSONObject, around: List<JSONObject>): List<String> = buildList {
        fun yes(key: String) = tags.optString(key).let { it.isNotEmpty() && it != "no" }
        if (around.any { it.optString("amenity") == "place_of_worship" }) add("مسجد")
        if (yes("toilets") || around.any { it.optString("amenity") == "toilets" }) add("دورة مياه")
        if (yes("shop") || around.any { it.has("shop") }) add("بقالة")
        if (yes("compressed_air")) add("هواء إطارات")
        if (yes("car_wash")) add("غسيل")
    }

    private fun post(query: String): String {
        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 10_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("User-Agent", "Mahattati-Android/0.1")
            conn.outputStream.use {
                it.write(("data=" + URLEncoder.encode(query, "UTF-8")).toByteArray())
            }
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
