package ee.taltech.gmapapp25f

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.IBinder
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ee.taltech.gmapapp25f.AppConstants.ACTION_ADD_CHECKPOINT
import ee.taltech.gmapapp25f.AppConstants.ACTION_ADD_WAYPOINT
import ee.taltech.gmapapp25f.AppConstants.ACTION_UPDATE_SETTINGS
import ee.taltech.gmapapp25f.AppConstants.EXTRA_ACTION_ID
import ee.taltech.gmapapp25f.AppConstants.EXTRA_ACTION_TYPE
import ee.taltech.gmapapp25f.AppConstants.EXTRA_LATITUDE
import ee.taltech.gmapapp25f.AppConstants.EXTRA_LONGITUDE
import ee.taltech.gmapapp25f.AppConstants.EXTRA_SESSION_ID
import ee.taltech.gmapapp25f.AppConstants.EXTRA_TIMESTAMP_MS
import ee.taltech.gmapapp25f.AppConstants.LOCATION_INTENT_ACTION
import ee.taltech.gmapapp25f.AppConstants.LOCATION_INTENT_EXTRA_LOCATION
import ee.taltech.gmapapp25f.AppConstants.TRACKING_ACTION_INTENT_ACTION

// permissions are taken care of in MainActivity
@SuppressLint("MissingPermission")
class LocationService : Service() {
    companion object {
        private val TAG = this::class.java.declaringClass!!.simpleName
        const val NOTIFICATION_ID = 1234
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var trackingRepository: TrackingRepository
    private lateinit var trackingPreferences: TrackingPreferences
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isTracking = false
    private var activeSessionId: Long? = null

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        trackingRepository = TrackingRepository(this)
        trackingPreferences = TrackingPreferences(this)
        activeSessionId = trackingPreferences.getActiveSessionId()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_ADD_CHECKPOINT) {
            handleAddCheckpoint()
            return START_STICKY
        }
        if (action == ACTION_ADD_WAYPOINT) {
            handleAddWaypoint()
            return START_STICKY
        }
        if (action == ACTION_UPDATE_SETTINGS) {
            if (isTracking) {
                deactivateLocationUpdates()
                activateLocationUpdates()
            }
            return START_STICKY
        }
        val sessionId = intent?.getLongExtra(EXTRA_SESSION_ID, -1L)?.takeIf { it > 0L }
        if (sessionId != null) {
            activeSessionId = sessionId
            trackingPreferences.setActiveSessionId(sessionId)
        }
        if (!isTracking) {
            resetTrackingState()
            activateForegroundService()
            activateLocationUpdates()
            isTracking = true
        }
        return START_STICKY
    }

    // ============== Location  ================

    private var prevLocation: Location? = null
    private var lastLocation: Location? = null
    private var distance = 0.0
    private var trackingStartTimeMs: Long? = null
    private val jumpFilter = LocationJumpFilter()
    private var lastCheckpointDistanceMeters = 0.0
    private var lastCheckpointTimeMs: Long? = null
    private var lastCheckpointLatitude: Double? = null
    private var lastCheckpointLongitude: Double? = null
    private var lastWaypointDistanceMeters = 0.0
    private var lastWaypointTimeMs: Long? = null
    private var lastWaypointLatitude: Double? = null
    private var lastWaypointLongitude: Double? = null

    private fun buildLocationRequest(): LocationRequest {
        val intervalMs = trackingPreferences.getGpsUpdateIntervalMs()
        return LocationRequest
            .Builder(intervalMs)
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis((intervalMs / 2).coerceAtLeast(500L))
            .setMinUpdateDistanceMeters(1f)
            .build()
    }

    private var locationCallback: LocationCallback = object : LocationCallback() {
        override fun onLocationResult(locationResult: LocationResult) {
            locationResult.locations.forEachIndexed { idx, location ->
                locationReceived(location)
            }
        }
    }

    private fun locationReceived(location: Location) {
        val timestampMs = locationTimestamp(location)
        if (!jumpFilter.shouldAccept(location, timestampMs)) {
            return
        }
        if (trackingStartTimeMs == null) {
            trackingStartTimeMs = timestampMs
        }
        prevLocation?.apply {
            distance += location.distanceTo(this)
        }

        // TODO: broadcast location, etc
        val locationIntent = Intent(LOCATION_INTENT_ACTION)
        locationIntent.putExtra(LOCATION_INTENT_EXTRA_LOCATION, location)
        // TODO: replace LocalBroadcastManager with flow
        LocalBroadcastManager.getInstance(applicationContext)
            .sendBroadcast(locationIntent)

        val stats = buildNotificationStats(timestampMs, location)
        updateNotification(stats)
        prevLocation = location
        lastLocation = location
    }


    private fun activateLocationUpdates() {
        try {
            fusedLocationClient.requestLocationUpdates(
                buildLocationRequest(),
                locationCallback,
                Looper.myLooper()
            )
        } catch (securityException: SecurityException) {
            stopSelf()
        }
    }

    private fun deactivateLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
    }

    // ============== Foreground Service  ================
    private fun activateForegroundService() {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID, //
            buildNotification(this, emptyNotificationStats()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        )
    }

    // ============== Notification  ================
    private fun buildNotification(
        context: Context,
        stats: NotificationStats
    ): Notification {
        val notificationIntent = Intent(
            context,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            123,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val contentView = buildRemoteViews(stats)
        val expandedView = buildRemoteViews(stats)
        val checkpointAction = actionPendingIntent(context, ACTION_ADD_CHECKPOINT)
        val waypointAction = actionPendingIntent(context, ACTION_ADD_WAYPOINT)

        return NotificationCompat.Builder(context, AppConstants.NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Tracking")
            .setContentText(
                "Distance: ${stats.overallDistanceText} | Pace: ${stats.overallPaceText}"
            )
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSound(null)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(contentView)
            .setCustomBigContentView(expandedView)
            .addAction(
                NotificationCompat.Action.Builder(
                    IconCompat.createWithResource(context, android.R.drawable.ic_input_add),
                    "Add CP",
                    checkpointAction
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    IconCompat.createWithResource(context, android.R.drawable.ic_menu_mylocation),
                    "Add WP",
                    waypointAction
                ).build()
            )
            .build()
    }


    // ============== NOT USED ================
    override fun onBind(intent: Intent): IBinder {
        TODO("Return the communication channel to the service.")
    }

    override fun onDestroy() {
        deactivateLocationUpdates()
        stopForeground(STOP_FOREGROUND_REMOVE)
        isTracking = false
        activeSessionId = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun resetTrackingState() {
        prevLocation = null
        lastLocation = null
        distance = 0.0
        trackingStartTimeMs = null
        jumpFilter.reset()
        lastCheckpointDistanceMeters = 0.0
        lastCheckpointTimeMs = null
        lastCheckpointLatitude = null
        lastCheckpointLongitude = null
        lastWaypointDistanceMeters = 0.0
        lastWaypointTimeMs = null
        lastWaypointLatitude = null
        lastWaypointLongitude = null
    }

    private fun updateNotification(stats: NotificationStats) {
        val notification = buildNotification(this, stats)
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
    }

    private fun buildRemoteViews(stats: NotificationStats): RemoteViews {
        val views = RemoteViews(packageName, R.layout.notification_tracking)
        views.setTextViewText(R.id.notification_title, "GPS Tracking")
        views.setTextViewText(R.id.notification_overall_distance, stats.overallDistanceText)
        views.setTextViewText(R.id.notification_overall_duration, stats.overallDurationText)
        views.setTextViewText(R.id.notification_overall_pace, stats.overallPaceText)
        views.setTextViewText(R.id.notification_checkpoint_distance, stats.checkpointDistanceText)
        views.setTextViewText(R.id.notification_checkpoint_direct, stats.checkpointDirectText)
        views.setTextViewText(R.id.notification_checkpoint_pace, stats.checkpointPaceText)
        views.setTextViewText(R.id.notification_waypoint_distance, stats.waypointDistanceText)
        views.setTextViewText(R.id.notification_waypoint_direct, stats.waypointDirectText)
        views.setTextViewText(R.id.notification_waypoint_pace, stats.waypointPaceText)
        return views
    }

    private fun actionPendingIntent(context: Context, action: String): PendingIntent {
        val intent = Intent(context, LocationService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            context,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun handleAddCheckpoint() {
        val sessionId = activeSessionId ?: trackingPreferences.getActiveSessionId() ?: return
        val location = lastLocation ?: return
        val timestampMs = locationTimestamp(location)
        serviceScope.launch {
            val checkpoint = trackingRepository.insertCheckpoint(
                sessionId = sessionId,
                latitude = location.latitude,
                longitude = location.longitude,
                timestampMs = timestampMs
            )
            if (checkpoint != null) {
                lastCheckpointDistanceMeters = distance
                lastCheckpointTimeMs = timestampMs
                lastCheckpointLatitude = checkpoint.latitude
                lastCheckpointLongitude = checkpoint.longitude
                updateNotification(buildNotificationStats(timestampMs, location))
                broadcastAction(
                    type = TrackingActionType.CHECKPOINT,
                    actionId = checkpoint.id,
                    sessionId = sessionId,
                    latitude = checkpoint.latitude,
                    longitude = checkpoint.longitude,
                    timestampMs = checkpoint.timestampMs
                )
            }
        }
    }

    private fun handleAddWaypoint() {
        val location = lastLocation ?: return
        val timestampMs = locationTimestamp(location)
        lastWaypointDistanceMeters = distance
        lastWaypointTimeMs = timestampMs
        lastWaypointLatitude = location.latitude
        lastWaypointLongitude = location.longitude
        updateNotification(buildNotificationStats(timestampMs, location))
        broadcastAction(
            type = TrackingActionType.WAYPOINT,
            actionId = null,
            sessionId = activeSessionId,
            latitude = location.latitude,
            longitude = location.longitude,
            timestampMs = timestampMs
        )
    }

    private fun broadcastAction(
        type: TrackingActionType,
        actionId: Long?,
        sessionId: Long?,
        latitude: Double,
        longitude: Double,
        timestampMs: Long
    ) {
        val intent = Intent(TRACKING_ACTION_INTENT_ACTION).apply {
            putExtra(EXTRA_ACTION_TYPE, type.name)
            if (actionId != null) {
                putExtra(EXTRA_ACTION_ID, actionId)
            }
            if (sessionId != null) {
                putExtra(EXTRA_SESSION_ID, sessionId)
            }
            putExtra(EXTRA_LATITUDE, latitude)
            putExtra(EXTRA_LONGITUDE, longitude)
            putExtra(EXTRA_TIMESTAMP_MS, timestampMs)
        }
        LocalBroadcastManager.getInstance(applicationContext).sendBroadcast(intent)
    }

    private fun locationTimestamp(location: Location): Long {
        return if (location.time > 0L) {
            location.time
        } else {
            System.currentTimeMillis()
        }
    }

    private fun paceSecondsPerKm(currentTimestampMs: Long): Double? {
        val startTimeMs = trackingStartTimeMs ?: return null
        val elapsedMs = currentTimestampMs - startTimeMs
        if (elapsedMs <= 0L || distance <= 0.0) {
            return null
        }
        val distanceKm = distance / 1000.0
        return elapsedMs / 1000.0 / distanceKm
    }

    private fun paceSecondsPerKm(durationMs: Long, distanceMeters: Double): Double? {
        if (durationMs <= 0L || distanceMeters <= 0.0) {
            return null
        }
        val distanceKm = distanceMeters / 1000.0
        return durationMs / 1000.0 / distanceKm
    }

    private fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.toInt()} m"
        } else {
            String.format("%.2f km", meters / 1000.0)
        }
    }

    private fun formatDistanceOptional(meters: Double?): String {
        return if (meters == null) {
            "--"
        } else {
            formatDistance(meters)
        }
    }

    private fun formatDuration(durationMs: Long?): String {
        if (durationMs == null || durationMs <= 0L) {
            return "--"
        }
        val totalSeconds = durationMs / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return String.format("%d:%02d:%02d", hours, minutes, seconds)
    }

    private fun formatPace(secondsPerKm: Double?): String {
        if (secondsPerKm == null || secondsPerKm.isNaN() || secondsPerKm.isInfinite()) {
            return "--"
        }
        val totalSeconds = secondsPerKm.toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%d:%02d min/km", minutes, seconds)
    }

    private fun distanceMeters(
        fromLatitude: Double,
        fromLongitude: Double,
        toLatitude: Double,
        toLongitude: Double
    ): Double {
        val results = FloatArray(1)
        Location.distanceBetween(
            fromLatitude,
            fromLongitude,
            toLatitude,
            toLongitude,
            results
        )
        return results[0].toDouble()
    }

    private fun buildNotificationStats(
        timestampMs: Long,
        location: Location
    ): NotificationStats {
        val durationMs = trackingStartTimeMs?.let { (timestampMs - it).coerceAtLeast(0L) }
        val overallPace = paceSecondsPerKm(timestampMs)
        val checkpointDistanceMeters = if (lastCheckpointTimeMs == null) {
            0.0
        } else {
            (distance - lastCheckpointDistanceMeters).coerceAtLeast(0.0)
        }
        val checkpointPace = lastCheckpointTimeMs?.let { start ->
            paceSecondsPerKm((timestampMs - start).coerceAtLeast(0L), checkpointDistanceMeters)
        }
        val checkpointDirectMeters = if (lastCheckpointLatitude == null ||
            lastCheckpointLongitude == null
        ) {
            null
        } else {
            distanceMeters(
                lastCheckpointLatitude!!,
                lastCheckpointLongitude!!,
                location.latitude,
                location.longitude
            )
        }
        val waypointDistanceMeters = if (lastWaypointTimeMs == null) {
            0.0
        } else {
            (distance - lastWaypointDistanceMeters).coerceAtLeast(0.0)
        }
        val waypointPace = lastWaypointTimeMs?.let { start ->
            paceSecondsPerKm((timestampMs - start).coerceAtLeast(0L), waypointDistanceMeters)
        }
        val waypointDirectMeters = if (lastWaypointLatitude == null ||
            lastWaypointLongitude == null
        ) {
            null
        } else {
            distanceMeters(
                lastWaypointLatitude!!,
                lastWaypointLongitude!!,
                location.latitude,
                location.longitude
            )
        }
        return NotificationStats(
            overallDistanceText = formatDistance(distance),
            overallDurationText = formatDuration(durationMs),
            overallPaceText = formatPace(overallPace),
            checkpointDistanceText = formatDistance(checkpointDistanceMeters),
            checkpointDirectText = formatDistanceOptional(checkpointDirectMeters),
            checkpointPaceText = formatPace(checkpointPace),
            waypointDistanceText = formatDistance(waypointDistanceMeters),
            waypointDirectText = formatDistanceOptional(waypointDirectMeters),
            waypointPaceText = formatPace(waypointPace)
        )
    }

    private fun emptyNotificationStats(): NotificationStats {
        return NotificationStats(
            overallDistanceText = formatDistance(0.0),
            overallDurationText = "--",
            overallPaceText = "--",
            checkpointDistanceText = formatDistance(0.0),
            checkpointDirectText = "--",
            checkpointPaceText = "--",
            waypointDistanceText = formatDistance(0.0),
            waypointDirectText = "--",
            waypointPaceText = "--"
        )
    }

    private data class NotificationStats(
        val overallDistanceText: String,
        val overallDurationText: String,
        val overallPaceText: String,
        val checkpointDistanceText: String,
        val checkpointDirectText: String,
        val checkpointPaceText: String,
        val waypointDistanceText: String,
        val waypointDirectText: String,
        val waypointPaceText: String
    )
}
