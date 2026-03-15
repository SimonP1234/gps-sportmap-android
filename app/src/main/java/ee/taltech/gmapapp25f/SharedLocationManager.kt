package ee.taltech.gmapapp25f

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.shareIn

@SuppressLint("MissingPermission")
class SharedLocationManager(
    context: Context,
    externalScope: CoroutineScope
) {
    val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    private val locationRequest = LocationRequest
        .Builder(2000)
        .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
        .setMinUpdateIntervalMillis(1000)
        .setMinUpdateDistanceMeters(1f)
        .build()

    private val _locationUpdates = callbackFlow<Location> {
        val jumpFilter = LocationJumpFilter()

        val locationCallback: LocationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.locations.forEachIndexed { idx, location ->
                    val timestampMs = if (location.time > 0L) {
                        location.time
                    } else {
                        System.currentTimeMillis()
                    }
                    if (jumpFilter.shouldAccept(location, timestampMs)) {
                        trySend(location)
                    }
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (securityException: SecurityException) {
            close(securityException)
            return@callbackFlow
        }

        // runs when flow has no more subscribers
        awaitClose {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        }
    }.shareIn(
        externalScope,
        replay = 0,
        started = SharingStarted.WhileSubscribed(5000)
    )

    fun locationFlow(): Flow<Location> {
        return _locationUpdates
    }
}
