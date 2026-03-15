package ee.taltech.gmapapp25f

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class TrackingSessionManager(context: Context) {
    private val appContext = context.applicationContext

    fun startTracking(sessionId: Long) {
        val intent = Intent(appContext, LocationService::class.java).apply {
            putExtra(AppConstants.EXTRA_SESSION_ID, sessionId)
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun stopTracking() {
        val intent = Intent(appContext, LocationService::class.java)
        appContext.stopService(intent)
    }

    fun updateSettings() {
        val intent = Intent(appContext, LocationService::class.java).apply {
            action = AppConstants.ACTION_UPDATE_SETTINGS
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun trackingLocations(): Flow<Location> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val location = intent?.getParcelableExtra<Location>(
                    AppConstants.LOCATION_INTENT_EXTRA_LOCATION
                )
                if (location != null) {
                    trySend(location)
                }
            }
        }

        val filter = IntentFilter(AppConstants.LOCATION_INTENT_ACTION)
        val broadcastManager = LocalBroadcastManager.getInstance(appContext)
        broadcastManager.registerReceiver(receiver, filter)
        awaitClose {
            broadcastManager.unregisterReceiver(receiver)
        }
    }

    fun trackingActions(): Flow<TrackingAction> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val typeName = intent?.getStringExtra(AppConstants.EXTRA_ACTION_TYPE)
                val type = typeName?.let { name ->
                    runCatching { TrackingActionType.valueOf(name) }.getOrNull()
                } ?: return
                val latitude = intent.getDoubleExtra(AppConstants.EXTRA_LATITUDE, Double.NaN)
                val longitude = intent.getDoubleExtra(AppConstants.EXTRA_LONGITUDE, Double.NaN)
                val timestampMs = intent.getLongExtra(AppConstants.EXTRA_TIMESTAMP_MS, -1L)
                if (latitude.isNaN() || longitude.isNaN() || timestampMs <= 0L) {
                    return
                }
                val actionId = intent.getLongExtra(AppConstants.EXTRA_ACTION_ID, -1L)
                    .takeIf { it > 0L }
                val sessionId = intent.getLongExtra(AppConstants.EXTRA_SESSION_ID, -1L)
                    .takeIf { it > 0L }
                trySend(
                    TrackingAction(
                        type = type,
                        actionId = actionId,
                        sessionId = sessionId,
                        latitude = latitude,
                        longitude = longitude,
                        timestampMs = timestampMs
                    )
                )
            }
        }

        val filter = IntentFilter(AppConstants.TRACKING_ACTION_INTENT_ACTION)
        val broadcastManager = LocalBroadcastManager.getInstance(appContext)
        broadcastManager.registerReceiver(receiver, filter)
        awaitClose {
            broadcastManager.unregisterReceiver(receiver)
        }
    }
}
