package app.mahattati.data

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

sealed interface LoadResult {
    data class Ready(val stations: List<Station>) : LoadResult
    data object NoLocation : LoadResult
    data object NoNetwork : LoadResult
}

/** Finds the current location, then the stations around it. Calls back on the main thread. */
class StationLoader(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val manager = context.getSystemService(LocationManager::class.java)
    private var listener: LocationListener? = null
    private var closed = false

    fun load(callback: (LoadResult) -> Unit) {
        locate { location ->
            if (location == null) {
                callback(LoadResult.NoLocation)
                return@locate
            }
            val heading = location.bearing.toDouble()
                .takeIf { location.hasBearing() && location.speed > 5 }
            worker.execute {
                val result = try {
                    LoadResult.Ready(
                        StationRepository.nearby(
                            GeoPoint(location.latitude, location.longitude), heading
                        )
                    )
                } catch (e: Exception) {
                    LoadResult.NoNetwork
                }
                main.post { if (!closed) callback(result) }
            }
        }
    }

    fun close() {
        closed = true
        stopLocating()
        worker.shutdownNow()
    }

    @SuppressLint("MissingPermission")
    private fun locate(callback: (Location?) -> Unit) {
        stopLocating()
        if (!hasPermission(context)) return callback(null)
        val providers = manager.getProviders(true)
        val last = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < FRESH_MS) return callback(last)

        val wanted = providers.filter { it != LocationManager.PASSIVE_PROVIDER }
        if (wanted.isEmpty()) return callback(last)
        fun finish(location: Location?) {
            if (listener == null) return
            stopLocating()
            callback(location)
        }
        // An explicit object: older Android versions call every method of this interface.
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) = finish(location)
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        listener = l
        wanted.forEach {
            runCatching { manager.requestLocationUpdates(it, 0L, 0f, l, Looper.getMainLooper()) }
        }
        main.postDelayed({ if (listener === l) finish(last) }, LOCATE_TIMEOUT_MS)
    }

    private fun stopLocating() {
        listener?.let { manager.removeUpdates(it) }
        listener = null
    }

    companion object {
        private const val FRESH_MS = 30_000L
        private const val LOCATE_TIMEOUT_MS = 15_000L
        val PERMISSIONS = listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)

        fun hasPermission(context: Context) =
            PERMISSIONS.any { context.checkSelfPermission(it) == PERMISSION_GRANTED }
    }
}
