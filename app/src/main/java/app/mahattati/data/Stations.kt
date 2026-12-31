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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

data class Station(
    val name: String,
    val point: GeoPoint,
    val distanceMeters: Double,
    val services: List<String>,
    val ahead: Boolean = false,
    val brand: String? = null,
    val hours: String? = null,
) {
    /** A guess for city driving: roads run longer than the straight line, at 40 km/h. */
    val minutes get() = maxOf(1, (distanceMeters * 1.3 / (40_000 / 60.0)).roundToInt())
}

object Service {
    const val MOSQUE = "مسجد"
    const val TOILET = "دورة مياه"
    const val SHOP = "تموينات"
    const val ATM = "صراف آلي"
    const val CAFE = "كافيه"
    const val REPAIR = "صيانة سيارات"
    const val AIR = "هواء إطارات"
    const val WASH = "غسيل"
    val ALL = listOf(MOSQUE, TOILET, SHOP, ATM, CAFE, REPAIR, AIR, WASH)
}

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

    /** Widens the search until it holds enough stations. Blocking: call off the main thread. */
    @Throws(IOException::class)
    fun fetch(here: GeoPoint): Area {
        lateinit var area: Area
        for (radius in listOf(5_000, 20_000, 50_000)) {
            area = Area(here, radius, System.currentTimeMillis(), post(query(here, radius)))
            if (parse(area.json, here, null).size >= ENOUGH) break
        }
        return area
    }

    fun query(here: GeoPoint, radius: Int): String {
        val near = "(around.s:$SERVICE_RADIUS)"
        return "[out:json][timeout:20];" +
            "nwr[\"amenity\"=\"fuel\"](around:$radius,${here.lat},${here.lon})->.s;" +
            "(.s;" +
            "nwr[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"]$near;" +
            "nwr[\"amenity\"~\"^(toilets|atm|cafe)$\"]$near;" +
            "nwr[\"shop\"~\"^(convenience|supermarket|car_repair|tyres)$\"]$near;" +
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
                name = first(tags, "name:ar", "name", "brand:ar", "brand", "operator")
                    ?: first(tags, "addr:street:ar", "addr:street")?.let { "محطة وقود ($it)" }
                    ?: "محطة وقود",
                point = point,
                distanceMeters = Geo.distance(here, point),
                services = services(tags, around),
                ahead = heading != null && Geo.isAhead(here, heading, point),
                brand = brand(tags),
                hours = first(tags, "opening_hours"),
            )
        }.sortedWith(compareByDescending<Station> { it.ahead }.thenBy { it.distanceMeters })
    }

    private fun first(tags: JSONObject, vararg keys: String) =
        keys.map { tags.optString(it) }.firstOrNull { it.isNotBlank() }

    /** Known chains are spelled many ways on the map, so they get one name. */
    private fun brand(tags: JSONObject): String? {
        val all = listOf("brand:ar", "brand", "name:ar", "name", "operator")
            .joinToString(" ") { tags.optString(it) }.lowercase()
        return CHAINS.firstOrNull { (_, words) -> words.any { it in all } }?.first
            ?: first(tags, "brand:ar", "brand")
    }

    private val CHAINS = listOf(
        "ساسكو" to listOf("ساسكو", "sasco"),
        "الدريس" to listOf("الدريس", "aldrees", "al drees", "al-drees"),
        "نفط" to listOf("محطات نفط", "شركة نفط", "naft"),
        "بترومين" to listOf("بترومين", "petromin"),
        "أرامكو" to listOf("أرامكو", "ارامكو", "aramco"),
        "أدنوك" to listOf("أدنوك", "ادنوك", "adnoc"),
        "التسهيلات" to listOf("التسهيلات", "tas'helat", "tashelat", "tas-helat"),
    )

    private fun services(tags: JSONObject, around: List<JSONObject>): List<String> = buildList {
        fun yes(key: String) = tags.optString(key).let { it.isNotEmpty() && it != "no" }
        fun amenity(value: String) = around.any { it.optString("amenity") == value }
        val shops = around.map { it.optString("shop") }
        if (amenity("place_of_worship")) add(Service.MOSQUE)
        if (yes("toilets") || amenity("toilets")) add(Service.TOILET)
        if (yes("shop") || "convenience" in shops || "supermarket" in shops) add(Service.SHOP)
        if (yes("atm") || amenity("atm")) add(Service.ATM)
        if (amenity("cafe")) add(Service.CAFE)
        if ("car_repair" in shops || "tyres" in shops) add(Service.REPAIR)
        if (yes("compressed_air")) add(Service.AIR)
        if (yes("car_wash")) add(Service.WASH)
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
