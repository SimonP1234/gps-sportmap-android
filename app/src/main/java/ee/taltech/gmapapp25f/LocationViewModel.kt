package ee.taltech.gmapapp25f

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TrackPoint(
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long,
    val speedMps: Double? = null
) {
    fun toLatLng(): LatLng = LatLng(latitude, longitude)
}

data class Waypoint(
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long
) {
    fun toLatLng(): LatLng = LatLng(latitude, longitude)
}

data class TrackingStats(
    val overallDistanceMeters: Double = 0.0,
    val overallDurationMs: Long? = null,
    val overallPaceSecondsPerKm: Double? = null,
    val checkpointDistanceMeters: Double = 0.0,
    val checkpointDirectDistanceMeters: Double? = null,
    val checkpointPaceSecondsPerKm: Double? = null,
    val waypointDistanceMeters: Double = 0.0,
    val waypointDirectDistanceMeters: Double? = null,
    val waypointPaceSecondsPerKm: Double? = null
)

data class PaceSettings(
    val fastMax: Double = 5.5,
    val moderateMax: Double = 7.0,
    val easyMax: Double = 8.5
)

data class TrackingUiState(
    val isTracking: Boolean = false,
    val currentLocation: Location? = null,
    val trackPoints: List<TrackPoint> = emptyList(),
    val checkpoints: List<Checkpoint> = emptyList(),
    val waypoint: Waypoint? = null,
    val stats: TrackingStats = TrackingStats(),
    val isCompassEnabled: Boolean = false,
    val compassHeadingDegrees: Float? = null,
    val sessions: List<SessionSummary> = emptyList(),
    val selectedSessionId: Long? = null,
    val selectedSessionTrack: List<TrackPoint> = emptyList(),
    val selectedSessionCheckpoints: List<Checkpoint> = emptyList(),
    val syncIntervalMs: Long = 15000L,
    val gpsUpdateIntervalMs: Long = 2000L,
    val paceSettings: PaceSettings = PaceSettings()
)

sealed class GpxExportEvent {
    data class Success(val uri: android.net.Uri, val sessionName: String) : GpxExportEvent()
    data class Failure(val message: String) : GpxExportEvent()
}

data class AuthUiState(
    val isAuthenticated: Boolean = false,
    val isGuest: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class LocationViewModel(application: Application) : AndroidViewModel(application) {
    private val sharedLocationManager = SharedLocationManager(application, viewModelScope)
    private val trackingSessionManager = TrackingSessionManager(application)
    private val trackingRepository = TrackingRepository(application)
    private val trackingPreferences = TrackingPreferences(application)
    private val compassManager = CompassManager(application)
    private val gpxExporter = GpxExporter(application)
    private val authStore = AuthStore(application)
    private val backendApi = BackendApi(AppConstants.API_BASE_URL, authStore)
    private val syncManager = SyncManager(
        repository = trackingRepository,
        preferences = trackingPreferences,
        authStore = authStore,
        api = backendApi
    )
    private val initialGuestMode = authStore.isGuestMode()

    private val _uiState = MutableStateFlow(TrackingUiState())
    val uiState: StateFlow<TrackingUiState> = _uiState.asStateFlow()
    private val _gpxExportEvents = MutableSharedFlow<GpxExportEvent>()
    val gpxExportEvents: SharedFlow<GpxExportEvent> = _gpxExportEvents.asSharedFlow()
    private val _authState = MutableStateFlow(
        AuthUiState(
            isAuthenticated = !authStore.getToken().isNullOrBlank() && !initialGuestMode,
            isGuest = initialGuestMode
        )
    )
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()
    private var syncJob: Job? = null
    private var sessionsJob: Job? = null

    private var trackingStartTimeMs: Long? = null
    private var lastTrackPoint: TrackPoint? = null
    private var totalDistanceMeters = 0.0
    private var lastCheckpointDistanceMeters = 0.0
    private var lastCheckpointTimeMs: Long? = null
    private var lastCheckpointLatitude: Double? = null
    private var lastCheckpointLongitude: Double? = null
    private var lastWaypointDistanceMeters = 0.0
    private var lastWaypointTimeMs: Long? = null
    private var lastWaypointLatitude: Double? = null
    private var lastWaypointLongitude: Double? = null
    private var currentSessionId: Long? = null

    init {
        val syncInterval = trackingPreferences.getSyncIntervalMs()
        val gpsInterval = trackingPreferences.getGpsUpdateIntervalMs()
        val paceSettings = PaceSettings(
            fastMax = trackingPreferences.getPaceFastMax(),
            moderateMax = trackingPreferences.getPaceModerateMax(),
            easyMax = trackingPreferences.getPaceEasyMax()
        )
        _uiState.update {
            it.copy(
                syncIntervalMs = syncInterval,
                gpsUpdateIntervalMs = gpsInterval,
                paceSettings = paceSettings
            )
        }
        observeSessions()
        observeForegroundLocationUpdates()
        observeTrackingLocationUpdates()
        observeTrackingActions()
        observeCompassUpdates()
        if (_authState.value.isAuthenticated) {
            viewModelScope.launch {
                syncManager.ensureReferenceData()
                syncManager.syncPendingSessions()
            }
        }
    }

    fun startTracking() {
        if (_uiState.value.isTracking) {
            return
        }
        resetTrackingState()
        val startTimeMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                isTracking = true,
                trackPoints = emptyList(),
                checkpoints = emptyList(),
                waypoint = null,
                stats = TrackingStats(),
                selectedSessionId = null,
                selectedSessionTrack = emptyList(),
                selectedSessionCheckpoints = emptyList()
            )
        }
        viewModelScope.launch {
            val sessionName = formatSessionName(startTimeMs)
            val sessionId = trackingRepository.createSession(startTimeMs, sessionName)
            if (sessionId <= 0L) {
                _uiState.update { it.copy(isTracking = false) }
                return@launch
            }
            if (!_uiState.value.isTracking) {
                trackingRepository.deleteSession(sessionId)
                return@launch
            }
            currentSessionId = sessionId
            trackingPreferences.setActiveSessionId(sessionId)
            trackingSessionManager.startTracking(sessionId)
            startSyncLoop(sessionId)
        }
    }

    fun stopTracking() {
        if (!_uiState.value.isTracking) {
            return
        }
        trackingSessionManager.stopTracking()
        _uiState.update { it.copy(isTracking = false) }
        stopSyncLoop()
        val sessionId = currentSessionId
        currentSessionId = null
        trackingPreferences.clearActiveSessionId()
        val endTimeMs = System.currentTimeMillis()
        if (sessionId != null) {
            viewModelScope.launch {
                trackingRepository.finishSession(sessionId, endTimeMs, totalDistanceMeters)
                if (_authState.value.isAuthenticated) {
                    syncManager.syncSession(sessionId)
                }
            }
        }
    }

    fun addCheckpoint() {
        val location = _uiState.value.currentLocation ?: return
        if (!_uiState.value.isTracking) {
            return
        }
        val timestampMs = locationTimestamp(location)
        val sessionId = currentSessionId ?: return
        viewModelScope.launch {
            val checkpoint = trackingRepository.insertCheckpoint(
                sessionId = sessionId,
                latitude = location.latitude,
                longitude = location.longitude,
                timestampMs = timestampMs
            ) ?: return@launch
            lastCheckpointDistanceMeters = totalDistanceMeters
            lastCheckpointTimeMs = timestampMs
            lastCheckpointLatitude = location.latitude
            lastCheckpointLongitude = location.longitude
            val stats = buildStats(timestampMs, location)
            _uiState.update {
                it.copy(
                    checkpoints = it.checkpoints + checkpoint,
                    stats = stats
                )
            }
        }
    }

    fun addWaypoint() {
        val location = _uiState.value.currentLocation ?: return
        if (!_uiState.value.isTracking) {
            return
        }
        val waypoint = Waypoint(
            latitude = location.latitude,
            longitude = location.longitude,
            timestampMs = locationTimestamp(location)
        )
        lastWaypointDistanceMeters = totalDistanceMeters
        lastWaypointTimeMs = waypoint.timestampMs
        lastWaypointLatitude = waypoint.latitude
        lastWaypointLongitude = waypoint.longitude
        val stats = buildStats(waypoint.timestampMs, location)
        _uiState.update { it.copy(waypoint = waypoint, stats = stats) }
    }

    fun setCompassEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isCompassEnabled = enabled) }
    }

    fun login(email: String, password: String) {
        if (_authState.value.isLoading) {
            return
        }
        _authState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val response = backendApi.login(email.trim(), password)
                authStore.setToken(response.token)
                _authState.update { it.copy(isAuthenticated = true, isGuest = false, isLoading = false) }
                syncManager.ensureReferenceData()
                syncManager.syncPendingSessions()
                currentSessionId?.let { sessionId ->
                    if (_uiState.value.isTracking) {
                        startSyncLoop(sessionId)
                    }
                }
            } catch (_: Exception) {
                _authState.update {
                    it.copy(isLoading = false, errorMessage = "Login failed.")
                }
            }
        }
    }

    fun register(firstName: String, lastName: String, email: String, password: String) {
        if (_authState.value.isLoading) {
            return
        }
        _authState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val response = backendApi.register(
                    email = email.trim(),
                    password = password,
                    firstName = firstName.trim(),
                    lastName = lastName.trim()
                )
                authStore.setToken(response.token)
                _authState.update { it.copy(isAuthenticated = true, isGuest = false, isLoading = false) }
                syncManager.ensureReferenceData()
                syncManager.syncPendingSessions()
                currentSessionId?.let { sessionId ->
                    if (_uiState.value.isTracking) {
                        startSyncLoop(sessionId)
                    }
                }
            } catch (_: Exception) {
                _authState.update {
                    it.copy(isLoading = false, errorMessage = "Registration failed.")
                }
            }
        }
    }

    fun logout() {
        authStore.clear()
        stopSyncLoop()
        _authState.update {
            it.copy(isAuthenticated = false, isGuest = false, isLoading = false, errorMessage = null)
        }
    }

    fun continueOffline() {
        if (_authState.value.isLoading) {
            return
        }
        authStore.setGuestMode(true)
        stopSyncLoop()
        _authState.update {
            it.copy(isAuthenticated = false, isGuest = true, isLoading = false, errorMessage = null)
        }
    }

    fun setSyncIntervalMs(intervalMs: Long) {
        trackingPreferences.setSyncIntervalMs(intervalMs)
        _uiState.update { it.copy(syncIntervalMs = intervalMs) }
        val sessionId = currentSessionId
        if (_uiState.value.isTracking && sessionId != null) {
            startSyncLoop(sessionId)
        }
    }

    fun setGpsUpdateIntervalMs(intervalMs: Long) {
        trackingPreferences.setGpsUpdateIntervalMs(intervalMs)
        _uiState.update { it.copy(gpsUpdateIntervalMs = intervalMs) }
        if (_uiState.value.isTracking) {
            trackingSessionManager.updateSettings()
        }
    }

    fun resumeSession(sessionId: Long) {
        if (_uiState.value.isTracking) {
            return
        }
        viewModelScope.launch {
            val session = trackingRepository.getSession(sessionId) ?: return@launch
            val points = trackingRepository.getSessionLocations(sessionId)
            val checkpoints = trackingRepository.getSessionCheckpoints(sessionId)

            val totalDistance = calculateTotalDistance(points)
            totalDistanceMeters = totalDistance
            trackingStartTimeMs = session.startTimeMs
            lastTrackPoint = points.lastOrNull()
            lastWaypointDistanceMeters = 0.0
            lastWaypointTimeMs = null
            lastWaypointLatitude = null
            lastWaypointLongitude = null

            if (checkpoints.isEmpty()) {
                lastCheckpointDistanceMeters = 0.0
                lastCheckpointTimeMs = null
                lastCheckpointLatitude = null
                lastCheckpointLongitude = null
            } else {
                val lastCheckpoint = checkpoints.last()
                lastCheckpointDistanceMeters = distanceAtTimestamp(points, lastCheckpoint.timestampMs)
                lastCheckpointTimeMs = lastCheckpoint.timestampMs
                lastCheckpointLatitude = lastCheckpoint.latitude
                lastCheckpointLongitude = lastCheckpoint.longitude
            }

            val stats = if (points.isEmpty()) {
                TrackingStats()
            } else {
                buildStats(points.last().timestampMs, _uiState.value.currentLocation)
            }

            currentSessionId = sessionId
            trackingPreferences.setActiveSessionId(sessionId)
            _uiState.update {
                it.copy(
                    isTracking = true,
                    trackPoints = points,
                    checkpoints = checkpoints,
                    waypoint = null,
                    stats = stats,
                    selectedSessionId = null,
                    selectedSessionTrack = emptyList(),
                    selectedSessionCheckpoints = emptyList()
                )
            }
            trackingSessionManager.startTracking(sessionId)
            startSyncLoop(sessionId)
        }
    }

    fun setPaceFastMax(minutesPerKm: Double) {
        updatePaceSettings { settings ->
            val maxAllowed = (settings.moderateMax - PACE_STEP).coerceAtLeast(PACE_FAST_RANGE.start)
            settings.copy(fastMax = minutesPerKm.coerceIn(PACE_FAST_RANGE.start, maxAllowed))
        }
    }

    fun setPaceModerateMax(minutesPerKm: Double) {
        updatePaceSettings { settings ->
            val minAllowed = (settings.fastMax + PACE_STEP).coerceAtMost(PACE_MODERATE_RANGE.endInclusive)
            val maxAllowed = (settings.easyMax - PACE_STEP).coerceAtLeast(minAllowed)
            settings.copy(moderateMax = minutesPerKm.coerceIn(minAllowed, maxAllowed))
        }
    }

    fun setPaceEasyMax(minutesPerKm: Double) {
        updatePaceSettings { settings ->
            val minAllowed = (settings.moderateMax + PACE_STEP).coerceAtMost(PACE_EASY_RANGE.endInclusive)
            settings.copy(easyMax = minutesPerKm.coerceIn(minAllowed, PACE_EASY_RANGE.endInclusive))
        }
    }

    private fun updatePaceSettings(update: (PaceSettings) -> PaceSettings) {
        val updated = update(_uiState.value.paceSettings)
        trackingPreferences.setPaceFastMax(updated.fastMax)
        trackingPreferences.setPaceModerateMax(updated.moderateMax)
        trackingPreferences.setPaceEasyMax(updated.easyMax)
        _uiState.update { it.copy(paceSettings = updated) }
    }

    fun selectSession(sessionId: Long) {
        viewModelScope.launch {
            val points = trackingRepository.getSessionLocations(sessionId)
            val checkpoints = trackingRepository.getSessionCheckpoints(sessionId)
            _uiState.update {
                it.copy(
                    selectedSessionId = sessionId,
                    selectedSessionTrack = points,
                    selectedSessionCheckpoints = checkpoints
                )
            }
        }
    }

    fun renameSession(sessionId: Long, name: String) {
        if (name.isBlank()) {
            return
        }
        viewModelScope.launch {
            val trimmed = name.trim()
            trackingRepository.renameSession(sessionId, trimmed)
            trackingPreferences.addPendingRename(sessionId)
            val remoteId = trackingRepository.getSessionRemoteId(sessionId)
            if (remoteId.isNullOrBlank() || !_authState.value.isAuthenticated) {
                return@launch
            }
            val synced = syncManager.syncSessionName(sessionId)
            if (synced) {
                trackingPreferences.removePendingRename(sessionId)
            }
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            trackingRepository.deleteSession(sessionId)
            _uiState.update {
                if (it.selectedSessionId == sessionId) {
                    it.copy(
                        selectedSessionId = null,
                        selectedSessionTrack = emptyList(),
                        selectedSessionCheckpoints = emptyList()
                    )
                } else {
                    it
                }
            }
        }
    }

    fun exportSessionGpx(sessionId: Long) {
        viewModelScope.launch {
            try {
                val session = trackingRepository.getSession(sessionId)
                if (session == null) {
                    _gpxExportEvents.emit(GpxExportEvent.Failure("Session not found."))
                    return@launch
                }
                val points = trackingRepository.getSessionLocations(sessionId)
                if (points.isEmpty()) {
                    _gpxExportEvents.emit(GpxExportEvent.Failure("Session has no GPS points."))
                    return@launch
                }
                val checkpoints = trackingRepository.getSessionCheckpoints(sessionId)
                val uri = gpxExporter.exportSession(session, points, checkpoints)
                _gpxExportEvents.emit(GpxExportEvent.Success(uri, session.name))
            } catch (exception: Exception) {
                _gpxExportEvents.emit(GpxExportEvent.Failure("Failed to export GPX."))
            }
        }
    }

    private fun observeSessions() {
        if (sessionsJob != null) {
            return
        }
        sessionsJob = viewModelScope.launch {
            trackingRepository.listSessions().collect { sessions ->
                _uiState.update { it.copy(sessions = sessions) }
            }
        }
    }

    private fun observeForegroundLocationUpdates() {
        viewModelScope.launch {
            trackingFlag()
                .flatMapLatest { isTracking ->
                    if (isTracking) {
                        emptyFlow()
                    } else {
                        sharedLocationManager.locationFlow()
                    }
                }
                .collect { location ->
                    _uiState.update { it.copy(currentLocation = location) }
                }
        }
    }

    private fun observeTrackingLocationUpdates() {
        viewModelScope.launch {
            trackingFlag()
                .flatMapLatest { isTracking ->
                    if (isTracking) {
                        trackingSessionManager.trackingLocations()
                    } else {
                        emptyFlow()
                    }
                }
                .collect { location ->
                    handleTrackingLocation(location)
                }
        }
    }

    private fun observeTrackingActions() {
        viewModelScope.launch {
            trackingSessionManager.trackingActions().collect { action ->
                when (action.type) {
                    TrackingActionType.CHECKPOINT -> handleCheckpointAction(action)
                    TrackingActionType.WAYPOINT -> handleWaypointAction(action)
                }
            }
        }
    }

    private fun handleCheckpointAction(action: TrackingAction) {
        if (!_uiState.value.isTracking) {
            return
        }
        val sessionId = currentSessionId ?: return
        if (action.sessionId != null && action.sessionId != sessionId) {
            return
        }
        val checkpointId = action.actionId ?: return
        val checkpoint = Checkpoint(
            id = checkpointId,
            sessionId = sessionId,
            latitude = action.latitude,
            longitude = action.longitude,
            timestampMs = action.timestampMs
        )
        lastCheckpointDistanceMeters = totalDistanceMeters
        lastCheckpointTimeMs = action.timestampMs
        lastCheckpointLatitude = action.latitude
        lastCheckpointLongitude = action.longitude
        val stats = buildStats(action.timestampMs, _uiState.value.currentLocation)
        _uiState.update {
            it.copy(
                checkpoints = it.checkpoints + checkpoint,
                stats = stats
            )
        }
    }

    private fun handleWaypointAction(action: TrackingAction) {
        if (!_uiState.value.isTracking) {
            return
        }
        val waypoint = Waypoint(
            latitude = action.latitude,
            longitude = action.longitude,
            timestampMs = action.timestampMs
        )
        lastWaypointDistanceMeters = totalDistanceMeters
        lastWaypointTimeMs = action.timestampMs
        lastWaypointLatitude = action.latitude
        lastWaypointLongitude = action.longitude
        val stats = buildStats(action.timestampMs, _uiState.value.currentLocation)
        _uiState.update { it.copy(waypoint = waypoint, stats = stats) }
    }

    private fun observeCompassUpdates() {
        viewModelScope.launch {
            compassManager.headingFlow().collect { heading ->
                _uiState.update { it.copy(compassHeadingDegrees = heading) }
            }
        }
    }

    private fun handleTrackingLocation(location: Location) {
        val timestampMs = locationTimestamp(location)
        val previous = lastTrackPoint
        var segmentDistance = 0.0
        if (previous == null) {
            trackingStartTimeMs = timestampMs
        } else {
            segmentDistance = distanceMeters(previous, location.latitude, location.longitude)
            totalDistanceMeters += segmentDistance
        }
        val speedMps = if (location.hasSpeed()) {
            location.speed.toDouble()
        } else if (previous != null) {
            val deltaSeconds = (timestampMs - previous.timestampMs) / 1000.0
            if (deltaSeconds > 0.0) {
                segmentDistance / deltaSeconds
            } else {
                null
            }
        } else {
            null
        }
        val point = TrackPoint(
            latitude = location.latitude,
            longitude = location.longitude,
            timestampMs = timestampMs,
            speedMps = speedMps
        )
        lastTrackPoint = point
        val stats = buildStats(timestampMs, location)
        _uiState.update {
            it.copy(
                currentLocation = location,
                trackPoints = it.trackPoints + point,
                stats = stats
            )
        }
        val sessionId = currentSessionId
        if (sessionId != null) {
            viewModelScope.launch {
                trackingRepository.insertLocation(sessionId, point)
            }
        }
    }

    private fun buildStats(nowTimestampMs: Long, currentLocation: Location?): TrackingStats {
        val startTimeMs = trackingStartTimeMs
        val overallPace = if (startTimeMs == null) {
            null
        } else {
            paceSecondsPerKm(nowTimestampMs - startTimeMs, totalDistanceMeters)
        }
        val durationMs = if (startTimeMs == null) {
            null
        } else {
            (nowTimestampMs - startTimeMs).coerceAtLeast(0L)
        }
        val checkpointDistance = if (lastCheckpointTimeMs == null) {
            0.0
        } else {
            totalDistanceMeters - lastCheckpointDistanceMeters
        }
        val checkpointDirectDistance = if (currentLocation == null ||
            lastCheckpointLatitude == null ||
            lastCheckpointLongitude == null
        ) {
            null
        } else {
            distanceMeters(
                lastCheckpointLatitude!!,
                lastCheckpointLongitude!!,
                currentLocation.latitude,
                currentLocation.longitude
            )
        }
        val checkpointPace = if (lastCheckpointTimeMs == null) {
            null
        } else {
            paceSecondsPerKm(nowTimestampMs - lastCheckpointTimeMs!!, checkpointDistance)
        }
        val waypointDistance = if (lastWaypointTimeMs == null) {
            0.0
        } else {
            totalDistanceMeters - lastWaypointDistanceMeters
        }
        val waypointDirectDistance = if (currentLocation == null ||
            lastWaypointLatitude == null ||
            lastWaypointLongitude == null
        ) {
            null
        } else {
            distanceMeters(
                lastWaypointLatitude!!,
                lastWaypointLongitude!!,
                currentLocation.latitude,
                currentLocation.longitude
            )
        }
        val waypointPace = if (lastWaypointTimeMs == null) {
            null
        } else {
            paceSecondsPerKm(nowTimestampMs - lastWaypointTimeMs!!, waypointDistance)
        }
        return TrackingStats(
            overallDistanceMeters = totalDistanceMeters,
            overallDurationMs = durationMs,
            overallPaceSecondsPerKm = overallPace,
            checkpointDistanceMeters = checkpointDistance,
            checkpointDirectDistanceMeters = checkpointDirectDistance,
            checkpointPaceSecondsPerKm = checkpointPace,
            waypointDistanceMeters = waypointDistance,
            waypointDirectDistanceMeters = waypointDirectDistance,
            waypointPaceSecondsPerKm = waypointPace
        )
    }

    private fun locationTimestamp(location: Location): Long {
        return if (location.time > 0L) {
            location.time
        } else {
            System.currentTimeMillis()
        }
    }

    private fun paceSecondsPerKm(durationMs: Long, distanceMeters: Double): Double? {
        if (durationMs <= 0L || distanceMeters <= 0.0) {
            return null
        }
        val distanceKm = distanceMeters / 1000.0
        return durationMs / 1000.0 / distanceKm
    }

    private fun distanceMeters(from: TrackPoint, to: TrackPoint): Double {
        return distanceMeters(from, to.latitude, to.longitude)
    }

    private fun distanceMeters(from: TrackPoint, toLatitude: Double, toLongitude: Double): Double {
        val results = FloatArray(1)
        Location.distanceBetween(
            from.latitude,
            from.longitude,
            toLatitude,
            toLongitude,
            results
        )
        return results[0].toDouble()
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

    private fun calculateTotalDistance(points: List<TrackPoint>): Double {
        if (points.size < 2) {
            return 0.0
        }
        var total = 0.0
        for (index in 1 until points.size) {
            total += distanceMeters(points[index - 1], points[index])
        }
        return total
    }

    private fun distanceAtTimestamp(points: List<TrackPoint>, timestampMs: Long): Double {
        if (points.size < 2) {
            return 0.0
        }
        var total = 0.0
        for (index in 1 until points.size) {
            val current = points[index]
            total += distanceMeters(points[index - 1], current)
            if (current.timestampMs >= timestampMs) {
                break
            }
        }
        return total
    }

    private fun trackingFlag() =
        uiState.map { it.isTracking }.distinctUntilChanged()

    private fun resetTrackingState() {
        trackingStartTimeMs = null
        lastTrackPoint = null
        totalDistanceMeters = 0.0
        lastCheckpointDistanceMeters = 0.0
        lastCheckpointTimeMs = null
        lastCheckpointLatitude = null
        lastCheckpointLongitude = null
        lastWaypointDistanceMeters = 0.0
        lastWaypointTimeMs = null
        lastWaypointLatitude = null
        lastWaypointLongitude = null
        currentSessionId = null
    }

    private fun startSyncLoop(sessionId: Long) {
        if (!_authState.value.isAuthenticated) {
            return
        }
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            syncManager.syncSession(sessionId)
            while (_uiState.value.isTracking && currentSessionId == sessionId) {
                val interval = trackingPreferences.getSyncIntervalMs()
                delay(interval)
                if (!_uiState.value.isTracking || currentSessionId != sessionId) {
                    break
                }
                syncManager.syncSession(sessionId)
            }
        }
    }

    private fun stopSyncLoop() {
        syncJob?.cancel()
        syncJob = null
    }

    private fun formatSessionName(startTimeMs: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return "Session ${formatter.format(Date(startTimeMs))}"
    }

    private companion object {
        const val PACE_STEP = 0.5
        val PACE_FAST_RANGE = 3.0..14.0
        val PACE_MODERATE_RANGE = 3.5..14.5
        val PACE_EASY_RANGE = 4.0..15.0
    }
}
