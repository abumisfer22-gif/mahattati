package app.mahattati.data

import org.json.JSONException
import org.json.JSONObject

/** A restorable copy of the log. [values] holds the stored settings by key. */
class Backup private constructor(val values: Map<String, Any>, val fillCount: Int) {
    companion object {
        private const val APP = "mahattati"
        private const val VERSION = 1
        private val NUMBERS = Regex("car|next_car|oil_(at|every)(_\\d+)?")
        private val TEXTS = Regex("list|cars|price(_\\d+)?")

        fun write(stored: Map<String, *>): String {
            val values = JSONObject()
            stored.forEach { (k, v) ->
                if (NUMBERS.matches(k) || TEXTS.matches(k)) values.put(k, v)
            }
            return JSONObject().put("app", APP).put("version", VERSION).put("values", values).toString()
        }

        /** Null when [text] is not a sound backup, so nothing is replaced by a broken file. */
        fun read(text: String): Backup? = try {
            val root = JSONObject(text)
            require(root.getString("app") == APP && root.getInt("version") <= VERSION)
            val json = root.getJSONObject("values")
            val values = mutableMapOf<String, Any>()
            json.keys().forEach { k ->
                if (NUMBERS.matches(k)) values[k] = json.getInt(k)
                if (TEXTS.matches(k)) values[k] = json.getString(k)
            }
            val fills = FillLog.parseFills(values["list"] as String?)
            val cars = FillLog.parseCars(values["cars"] as String?).map { it.id }
            require(cars.isNotEmpty() && cars.distinct() == cars)
            require(fills.all { it.car in cars } && fills.map { it.id }.distinct().size == fills.size)
            values["next_car"] = maxOf(values["next_car"] as Int? ?: 1, cars.max() + 1)
            Backup(values, fills.size)
        } catch (e: JSONException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
