package ee.taltech.gmapapp25f

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

data class SessionSummary(
    val id: Long,
    val name: String,
    val startTimeMs: Long,
    val endTimeMs: Long?,
    val totalDistanceMeters: Double
)

data class Checkpoint(
    val id: Long,
    val sessionId: Long,
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long
)

data class UnsyncedLocation(
    val id: Long,
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long
)

class TrackingRepository(context: Context) {
    private val dao = TrackingDatabase.getInstance(context.applicationContext).dao()

    suspend fun createSession(startTimeMs: Long, name: String): Long =
        withContext(Dispatchers.IO) {
            dao.insertSession(
                SessionEntity(
                    name = name,
                    startTimeMs = startTimeMs,
                    endTimeMs = null,
                    totalDistanceMeters = 0.0,
                    remoteId = null
                )
            )
        }

    suspend fun finishSession(sessionId: Long, endTimeMs: Long, totalDistanceMeters: Double) =
        withContext(Dispatchers.IO) {
            dao.finishSession(sessionId, endTimeMs, totalDistanceMeters)
        }

    suspend fun renameSession(sessionId: Long, name: String) = withContext(Dispatchers.IO) {
        dao.renameSession(sessionId, name)
    }

    suspend fun deleteSession(sessionId: Long) = withContext(Dispatchers.IO) {
        dao.deleteSession(sessionId)
    }

    fun listSessions(): Flow<List<SessionSummary>> = dao.listSessionSummaries()

    suspend fun listSessionsSnapshot(): List<SessionSummary> = withContext(Dispatchers.IO) {
        dao.listSessionSummaries().first()
    }

    suspend fun getSession(sessionId: Long): SessionSummary? = withContext(Dispatchers.IO) {
        dao.getSessionSummary(sessionId).first()
    }

    suspend fun insertLocation(sessionId: Long, point: TrackPoint) =
        withContext(Dispatchers.IO) {
            dao.insertLocation(
                LocationEntity(
                    sessionId = sessionId,
                    latitude = point.latitude,
                    longitude = point.longitude,
                    timestampMs = point.timestampMs,
                    speedMps = point.speedMps,
                    synced = false
                )
            )
        }

    suspend fun getSessionLocations(sessionId: Long): List<TrackPoint> =
        withContext(Dispatchers.IO) {
            dao.getSessionLocations(sessionId).first()
        }

    suspend fun setSessionRemoteId(sessionId: Long, remoteId: String) =
        withContext(Dispatchers.IO) {
            dao.setSessionRemoteId(sessionId, remoteId)
        }

    suspend fun getSessionRemoteId(sessionId: Long): String? = withContext(Dispatchers.IO) {
        dao.getSessionRemoteId(sessionId)
    }

    suspend fun getUnsyncedLocations(sessionId: Long, limit: Int): List<UnsyncedLocation> =
        withContext(Dispatchers.IO) {
            dao.getUnsyncedLocations(sessionId, limit)
        }

    suspend fun markLocationsSynced(locationIds: List<Long>) =
        withContext(Dispatchers.IO) {
            if (locationIds.isEmpty()) {
                return@withContext
            }
            dao.markLocationsSynced(locationIds)
        }

    suspend fun countUnsyncedLocations(sessionId: Long): Int = withContext(Dispatchers.IO) {
        dao.countUnsyncedLocations(sessionId)
    }

    suspend fun insertCheckpoint(
        sessionId: Long,
        latitude: Double,
        longitude: Double,
        timestampMs: Long
    ): Checkpoint? = withContext(Dispatchers.IO) {
        val rowId = dao.insertCheckpoint(
            CheckpointEntity(
                sessionId = sessionId,
                latitude = latitude,
                longitude = longitude,
                timestampMs = timestampMs
            )
        )
        if (rowId <= 0L) {
            null
        } else {
            Checkpoint(
                id = rowId,
                sessionId = sessionId,
                latitude = latitude,
                longitude = longitude,
                timestampMs = timestampMs
            )
        }
    }

    suspend fun getSessionCheckpoints(sessionId: Long): List<Checkpoint> =
        withContext(Dispatchers.IO) {
            dao.getSessionCheckpoints(sessionId).first()
        }
}
