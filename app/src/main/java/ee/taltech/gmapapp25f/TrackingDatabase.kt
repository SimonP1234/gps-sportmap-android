package ee.taltech.gmapapp25f

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.migration.Migration
import kotlinx.coroutines.flow.Flow

private const val DATABASE_NAME = "gmapapp.db"
private const val DATABASE_VERSION = 3

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Long? = null,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "start_time_ms")
    val startTimeMs: Long,
    @ColumnInfo(name = "end_time_ms")
    val endTimeMs: Long?,
    @ColumnInfo(name = "total_distance_meters")
    val totalDistanceMeters: Double,
    @ColumnInfo(name = "remote_id")
    val remoteId: String?
)

@Entity(
    tableName = "locations",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class LocationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Long? = null,
    @ColumnInfo(name = "session_id")
    val sessionId: Long,
    @ColumnInfo(name = "latitude")
    val latitude: Double,
    @ColumnInfo(name = "longitude")
    val longitude: Double,
    @ColumnInfo(name = "timestamp_ms")
    val timestampMs: Long,
    @ColumnInfo(name = "speed_mps")
    val speedMps: Double?,
    @ColumnInfo(name = "synced", defaultValue = "0")
    val synced: Boolean = false
)

@Entity(
    tableName = "checkpoints",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class CheckpointEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Long? = null,
    @ColumnInfo(name = "session_id")
    val sessionId: Long,
    @ColumnInfo(name = "latitude")
    val latitude: Double,
    @ColumnInfo(name = "longitude")
    val longitude: Double,
    @ColumnInfo(name = "timestamp_ms")
    val timestampMs: Long
)

@Dao
interface TrackingDao {
    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Query(
        "UPDATE sessions SET end_time_ms = :endTimeMs, total_distance_meters = :totalDistanceMeters " +
            "WHERE _id = :sessionId"
    )
    suspend fun finishSession(sessionId: Long, endTimeMs: Long, totalDistanceMeters: Double)

    @Query("UPDATE sessions SET name = :name WHERE _id = :sessionId")
    suspend fun renameSession(sessionId: Long, name: String)

    @Query("DELETE FROM sessions WHERE _id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query(
        "SELECT _id AS id, name, start_time_ms AS startTimeMs, end_time_ms AS endTimeMs, " +
            "total_distance_meters AS totalDistanceMeters " +
            "FROM sessions ORDER BY start_time_ms DESC"
    )
    fun listSessionSummaries(): Flow<List<SessionSummary>>

    @Query(
        "SELECT _id AS id, name, start_time_ms AS startTimeMs, end_time_ms AS endTimeMs, " +
            "total_distance_meters AS totalDistanceMeters " +
            "FROM sessions WHERE _id = :sessionId LIMIT 1"
    )
    fun getSessionSummary(sessionId: Long): Flow<SessionSummary?>

    @Insert
    suspend fun insertLocation(location: LocationEntity): Long

    @Query(
        "SELECT latitude, longitude, timestamp_ms AS timestampMs, speed_mps AS speedMps " +
            "FROM locations WHERE session_id = :sessionId ORDER BY timestamp_ms ASC"
    )
    fun getSessionLocations(sessionId: Long): Flow<List<TrackPoint>>

    @Query("UPDATE sessions SET remote_id = :remoteId WHERE _id = :sessionId")
    suspend fun setSessionRemoteId(sessionId: Long, remoteId: String)

    @Query("SELECT remote_id FROM sessions WHERE _id = :sessionId LIMIT 1")
    suspend fun getSessionRemoteId(sessionId: Long): String?

    @Query(
        "SELECT _id AS id, latitude, longitude, timestamp_ms AS timestampMs " +
            "FROM locations WHERE session_id = :sessionId AND synced = 0 " +
            "ORDER BY timestamp_ms ASC LIMIT :limit"
    )
    suspend fun getUnsyncedLocations(sessionId: Long, limit: Int): List<UnsyncedLocation>

    @Query("UPDATE locations SET synced = 1 WHERE _id IN (:locationIds)")
    suspend fun markLocationsSynced(locationIds: List<Long>)

    @Query("SELECT COUNT(*) FROM locations WHERE session_id = :sessionId AND synced = 0")
    suspend fun countUnsyncedLocations(sessionId: Long): Int

    @Insert
    suspend fun insertCheckpoint(checkpoint: CheckpointEntity): Long

    @Query(
        "SELECT _id AS id, session_id AS sessionId, latitude, longitude, timestamp_ms AS timestampMs " +
            "FROM checkpoints WHERE session_id = :sessionId ORDER BY timestamp_ms ASC"
    )
    fun getSessionCheckpoints(sessionId: Long): Flow<List<Checkpoint>>
}

@Database(
    entities = [SessionEntity::class, LocationEntity::class, CheckpointEntity::class],
    version = DATABASE_VERSION,
    exportSchema = false
)
abstract class TrackingDatabase : RoomDatabase() {
    abstract fun dao(): TrackingDao

    companion object {
        @Volatile
        private var INSTANCE: TrackingDatabase? = null

        fun getInstance(context: Context): TrackingDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): TrackingDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                TrackingDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_3, MIGRATION_2_3)
                .build()
        }

        private val MIGRATION_1_3 = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN remote_id TEXT")
                db.execSQL("ALTER TABLE locations ADD COLUMN synced INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN remote_id TEXT")
                db.execSQL("ALTER TABLE locations ADD COLUMN synced INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
