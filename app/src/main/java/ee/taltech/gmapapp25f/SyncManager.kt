package ee.taltech.gmapapp25f

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SyncManager(
    private val repository: TrackingRepository,
    private val preferences: TrackingPreferences,
    private val authStore: AuthStore,
    private val api: BackendApi
) {
    private val tag = "SyncManager"
    private val timeFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    suspend fun ensureReferenceData(): Boolean = withContext(Dispatchers.IO) {
        if (authStore.getToken().isNullOrBlank()) {
            Log.w(tag, "ensureReferenceData: missing auth token")
            return@withContext false
        }
        try {
            val (sessionTypes, sessionJson) = api.getGpsSessionTypes()
            preferences.setGpsSessionTypesJson(sessionJson)
            if (preferences.getGpsSessionTypeId().isNullOrBlank() && sessionTypes.isNotEmpty()) {
                preferences.setGpsSessionTypeId(sessionTypes.first().id)
            }
            val (locationTypes, locationJson) = api.getGpsLocationTypes()
            preferences.setGpsLocationTypesJson(locationJson)
            if (preferences.getGpsLocationTypeId().isNullOrBlank() && locationTypes.isNotEmpty()) {
                preferences.setGpsLocationTypeId(locationTypes.first().id)
            }
            Log.d(tag, "ensureReferenceData: ok (sessionTypes=${sessionTypes.size}, locationTypes=${locationTypes.size})")
            return@withContext true
        } catch (ex: Exception) {
            Log.e(tag, "ensureReferenceData: failed", ex)
            return@withContext false
        }
    }

    suspend fun syncSession(sessionId: Long) {
        Log.d(tag, "syncSession: start sessionId=$sessionId")
        if (authStore.getToken().isNullOrBlank()) {
            Log.w(tag, "syncSession: missing auth token")
            return
        }
        val referenceReady = ensureReferenceData()
        if (!referenceReady) {
            Log.w(tag, "syncSession: reference data not ready")
            return
        }
        val remoteId = repository.getSessionRemoteId(sessionId) ?: createRemoteSession(sessionId)
        if (remoteId.isNullOrBlank()) {
            Log.w(tag, "syncSession: missing remoteId after create")
            return
        }
        Log.d(tag, "syncSession: remoteId=$remoteId")
        val locationTypeId = preferences.getGpsLocationTypeId()
        if (locationTypeId.isNullOrBlank()) {
            Log.w(tag, "syncSession: missing gpsLocationTypeId")
            return
        }
        while (true) {
            val unsynced = repository.getUnsyncedLocations(sessionId, MAX_BATCH_SIZE)
            if (unsynced.isEmpty()) {
                Log.d(tag, "syncSession: no unsynced locations")
                break
            }
            Log.d(tag, "syncSession: uploading batch size=${unsynced.size}")
            val payload = unsynced.map { location ->
                GpsLocationCreateRequest(
                    recordedAt = formatUtc(location.timestampMs),
                    latitude = location.latitude,
                    longitude = location.longitude,
                    gpsLocationTypeId = locationTypeId
                )
            }
            try {
                val result = api.createLocationsBulk(remoteId, payload)
                Log.d(
                    tag,
                    "syncSession: bulk result added=${result.locationsAdded} " +
                        "received=${result.locationsReceived} sessionId=${result.gpsSessionId}"
                )
                repository.markLocationsSynced(unsynced.map { it.id })
                Log.d(tag, "syncSession: batch uploaded")
            } catch (ex: Exception) {
                Log.e(tag, "syncSession: batch upload failed", ex)
                break
            }
        }
        if (preferences.getPendingRenames().contains(sessionId)) {
            val synced = syncSessionName(sessionId, remoteId)
            if (synced) {
                preferences.removePendingRename(sessionId)
            }
        }
    }

    suspend fun syncPendingSessions() {
        Log.d(tag, "syncPendingSessions: start")
        val sessions = repository.listSessionsSnapshot()
        Log.d(tag, "syncPendingSessions: sessions=${sessions.size}")
        sessions.forEach { session ->
            val hasRemote = repository.getSessionRemoteId(session.id)
            val pending = repository.countUnsyncedLocations(session.id)
            if (hasRemote.isNullOrBlank() || pending > 0) {
                syncSession(session.id)
            }
        }
        syncPendingRenames()
    }

    private suspend fun createRemoteSession(sessionId: Long): String? {
        val session = repository.getSession(sessionId) ?: return null
        val typeId = preferences.getGpsSessionTypeId() ?: return null
        return try {
            val remoteId = api.createSession(
                GpsSessionCreateRequest(
                    name = session.name,
                    description = "Tracking session",
                    gpsSessionTypeId = typeId,
                    recordedAt = formatUtc(session.startTimeMs)
                )
            )
            repository.setSessionRemoteId(sessionId, remoteId)
            Log.d(tag, "createRemoteSession: created remoteId=$remoteId")
            remoteId
        } catch (ex: Exception) {
            Log.e(tag, "createRemoteSession: failed", ex)
            null
        }
    }

    suspend fun syncSessionName(sessionId: Long): Boolean {
        if (authStore.getToken().isNullOrBlank()) {
            Log.w(tag, "syncSessionName: missing auth token")
            return false
        }
        val remoteId = repository.getSessionRemoteId(sessionId) ?: return false
        return syncSessionName(sessionId, remoteId)
    }

    private suspend fun syncPendingRenames() {
        if (authStore.getToken().isNullOrBlank()) {
            return
        }
        val pending = preferences.getPendingRenames()
        if (pending.isEmpty()) {
            return
        }
        Log.d(tag, "syncPendingRenames: pending=${pending.size}")
        pending.forEach { sessionId ->
            val remoteId = repository.getSessionRemoteId(sessionId)
            if (remoteId.isNullOrBlank()) {
                return@forEach
            }
            val synced = syncSessionName(sessionId, remoteId)
            if (synced) {
                preferences.removePendingRename(sessionId)
            }
        }
    }

    private suspend fun syncSessionName(sessionId: Long, remoteId: String): Boolean {
        val local = repository.getSession(sessionId) ?: return false
        val remote = try {
            api.getSession(remoteId)
        } catch (ex: Exception) {
            Log.e(tag, "syncSessionName: failed to fetch remote session", ex)
            return false
        }
        if (remote.name != null && remote.name == local.name) {
            return true
        }
        val typeId = resolveSessionTypeId(remote.gpsSessionType) ?: return false
        val recordedAt = remote.recordedAt?.ifBlank { null } ?: formatUtc(local.startTimeMs)
        val description = if (!remote.description.isNullOrBlank()) {
            remote.description!!
        } else {
            "Tracking session"
        }
        val update = GpsSessionUpdateRequest(
            id = remoteId,
            name = local.name,
            description = description,
            recordedAt = recordedAt,
            paceMin = remote.paceMin,
            paceMax = remote.paceMax,
            gpsSessionTypeId = typeId
        )
        return try {
            api.updateSession(remoteId, update)
            Log.d(tag, "syncSessionName: updated remote name")
            true
        } catch (ex: Exception) {
            Log.e(tag, "syncSessionName: update failed", ex)
            false
        }
    }

    private fun resolveSessionTypeId(typeName: String?): String? {
        if (typeName.isNullOrBlank()) {
            return preferences.getGpsSessionTypeId()
        }
        val json = preferences.getGpsSessionTypesJson() ?: return preferences.getGpsSessionTypeId()
        val array = JSONArray(json)
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            if (item.optString("name") == typeName) {
                val id = item.optString("id")
                if (id.isNotBlank()) {
                    return id
                }
            }
        }
        return preferences.getGpsSessionTypeId()
    }

    private fun formatUtc(timestampMs: Long): String {
        return timeFormatter.format(Date(timestampMs))
    }

    companion object {
        private const val MAX_BATCH_SIZE = 50
    }
}
