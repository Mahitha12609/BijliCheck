package bijlicheck.vision.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import bijlicheck.vision.truth.Place
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.ceil

val PLACE_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

private const val WAIT_MS = 30_000L

/** Asks the phone once where it is. Null if location is off, not allowed or not found in time. */
suspend fun findPlace(context: Context): Place? {
    if (PLACE_PERMISSIONS.none { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    // Satellites are hard to see beside an indoor meter, so they come last.
    val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .firstOrNull { it in manager.allProviders && manager.isProviderEnabled(it) } ?: return null
    return withTimeoutOrNull(WAIT_MS) {
        suspendCancellableCoroutine { waiting ->
            val stop = CancellationSignal()
            waiting.invokeOnCancellation { stop.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, stop, ContextCompat.getMainExecutor(context)) {
                    if (waiting.isActive) waiting.resume(it?.let { at -> Place(at.latitude, at.longitude, ceil(at.accuracy).toInt()) })
                }
            } catch (_: SecurityException) {
                waiting.resume(null) // For example, only a rough location was allowed and GPS is the only source.
            }
        }
    }
}
