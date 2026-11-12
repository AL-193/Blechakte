package de.blechakte.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import de.blechakte.domain.AddressFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Ermittelt einmalig den aktuellen Standort und wandelt ihn in eine Adresse um.
 * Läuft nur auf Knopfdruck, nie im Hintergrund. Koordinaten werden nicht gespeichert.
 */
open class LocationService(private val context: Context) {

    sealed interface Result {
        data class Found(val address: String, val approximate: Boolean) : Result
        data object NoPermission : Result
        data object LocationOff : Result
        data object NoFix : Result
        data object NoAddress : Result
    }

    sealed interface Position {
        data class Found(val latitude: Double, val longitude: Double, val approximate: Boolean) : Position
        data object NoPermission : Position
        data object LocationOff : Position
        data object NoFix : Position
    }

    open fun hasPermission(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    suspend fun currentAddress(): Result {
        val position = when (val p = currentPosition()) {
            is Position.Found -> p
            Position.NoPermission -> return Result.NoPermission
            Position.LocationOff -> return Result.LocationOff
            Position.NoFix -> return Result.NoFix
        }
        val address = reverseGeocode(position.latitude, position.longitude) ?: return Result.NoAddress
        return Result.Found(address, position.approximate)
    }

    /** Einmalige Positionsbestimmung; die Koordinaten werden nirgends gespeichert. */
    open suspend fun currentPosition(): Position {
        if (!hasPermission()) return Position.NoPermission
        val manager = context.getSystemService(LocationManager::class.java)
        if (manager == null || !LocationManagerCompat.isLocationEnabled(manager)) return Position.LocationOff
        val precise = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val location = withTimeoutOrNull(TIMEOUT_MS) { locate(manager, precise) } ?: return Position.NoFix
        return Position.Found(location.latitude, location.longitude, approximate = !precise)
    }

    @SuppressLint("MissingPermission") // in currentPosition() geprüft
    private suspend fun locate(manager: LocationManager, precise: Boolean): Location? {
        val hasPlayServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        if (hasPlayServices) {
            val request = CurrentLocationRequest.Builder()
                .setPriority(if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setMaxUpdateAgeMillis(60_000)
                .setDurationMillis(TIMEOUT_MS)
                .build()
            val cancel = CancellationTokenSource()
            return suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { cancel.cancel() }
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(request, cancel.token)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
        // Geräte ohne Google-Dienste: Android-eigener Standortdienst.
        val provider = when {
            precise && manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> LocationManager.GPS_PROVIDER
        }
        val signal = CancellationSignal()
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                cont.resume(it)
            }
        }
    }

    private suspend fun reverseGeocode(latitude: Double, longitude: Double): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.GERMANY)
        val address: Address? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(latitude, longitude, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses.firstOrNull())
                        override fun onError(errorMessage: String?) = cont.resume(null)
                    })
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull() }.getOrNull()
            }
        }
        return address?.let {
            AddressFormat.format(it.thoroughfare, it.subThoroughfare, it.postalCode, it.locality, it.getAddressLine(0))
        }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
