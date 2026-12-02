package pl.mzych.dysonextended

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** False when the phone's location switch (quick settings) is off. */
fun isLocationOn(context: Context): Boolean =
    context.getSystemService(LocationManager::class.java).isLocationEnabled

/**
 * One approximate position fix for Settings → Home location (needs ACCESS_COARSE_LOCATION granted).
 * Tries the fused provider, then network, then GPS; gives up after 10 s and falls back to the last
 * known position. Returns null when nothing is available.
 */
@SuppressLint("MissingPermission")
suspend fun currentLocationOnce(context: Context): Location? {
    val lm = context.getSystemService(LocationManager::class.java)
    val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .firstOrNull { lm.hasProvider(it) && lm.isProviderEnabled(it) }
        ?: return null
    val fix = withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine<Location?> { cont ->
            val cancel = CancellationSignal()
            cont.invokeOnCancellation { cancel.cancel() }
            lm.getCurrentLocation(provider, cancel, context.mainExecutor) { loc -> if (cont.isActive) cont.resume(loc) }
        }
    }
    return fix ?: lm.getLastKnownLocation(provider)
}
