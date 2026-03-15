package ee.taltech.gmapapp25f

import android.content.Context

class TrackingPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun setActiveSessionId(sessionId: Long) {
        prefs.edit().putLong(KEY_ACTIVE_SESSION_ID, sessionId).apply()
    }

    fun getActiveSessionId(): Long? {
        val value = prefs.getLong(KEY_ACTIVE_SESSION_ID, -1L)
        return if (value > 0L) value else null
    }

    fun clearActiveSessionId() {
        prefs.edit().remove(KEY_ACTIVE_SESSION_ID).apply()
    }

    fun setSyncIntervalMs(intervalMs: Long) {
        prefs.edit().putLong(KEY_SYNC_INTERVAL_MS, intervalMs).apply()
    }

    fun getSyncIntervalMs(): Long {
        return prefs.getLong(KEY_SYNC_INTERVAL_MS, DEFAULT_SYNC_INTERVAL_MS)
    }

    fun setGpsUpdateIntervalMs(intervalMs: Long) {
        prefs.edit().putLong(KEY_GPS_UPDATE_INTERVAL_MS, intervalMs).apply()
    }

    fun getGpsUpdateIntervalMs(): Long {
        return prefs.getLong(KEY_GPS_UPDATE_INTERVAL_MS, DEFAULT_GPS_UPDATE_INTERVAL_MS)
    }

    fun setGpsSessionTypeId(typeId: String) {
        prefs.edit().putString(KEY_GPS_SESSION_TYPE_ID, typeId).apply()
    }

    fun getGpsSessionTypeId(): String? {
        return prefs.getString(KEY_GPS_SESSION_TYPE_ID, null)
    }

    fun setGpsLocationTypeId(typeId: String) {
        prefs.edit().putString(KEY_GPS_LOCATION_TYPE_ID, typeId).apply()
    }

    fun getGpsLocationTypeId(): String? {
        return prefs.getString(KEY_GPS_LOCATION_TYPE_ID, null)
    }

    fun setGpsSessionTypesJson(json: String) {
        prefs.edit().putString(KEY_GPS_SESSION_TYPES_JSON, json).apply()
    }

    fun getGpsSessionTypesJson(): String? {
        return prefs.getString(KEY_GPS_SESSION_TYPES_JSON, null)
    }

    fun setGpsLocationTypesJson(json: String) {
        prefs.edit().putString(KEY_GPS_LOCATION_TYPES_JSON, json).apply()
    }

    fun getGpsLocationTypesJson(): String? {
        return prefs.getString(KEY_GPS_LOCATION_TYPES_JSON, null)
    }

    fun setPaceFastMax(minutesPerKm: Double) {
        prefs.edit().putFloat(KEY_PACE_FAST_MAX, minutesPerKm.toFloat()).apply()
    }

    fun getPaceFastMax(): Double {
        return prefs.getFloat(KEY_PACE_FAST_MAX, DEFAULT_PACE_FAST_MAX.toFloat()).toDouble()
    }

    fun setPaceModerateMax(minutesPerKm: Double) {
        prefs.edit().putFloat(KEY_PACE_MODERATE_MAX, minutesPerKm.toFloat()).apply()
    }

    fun getPaceModerateMax(): Double {
        return prefs.getFloat(KEY_PACE_MODERATE_MAX, DEFAULT_PACE_MODERATE_MAX.toFloat()).toDouble()
    }

    fun setPaceEasyMax(minutesPerKm: Double) {
        prefs.edit().putFloat(KEY_PACE_EASY_MAX, minutesPerKm.toFloat()).apply()
    }

    fun getPaceEasyMax(): Double {
        return prefs.getFloat(KEY_PACE_EASY_MAX, DEFAULT_PACE_EASY_MAX.toFloat()).toDouble()
    }

    fun addPendingRename(sessionId: Long) {
        val updated = getPendingRenameSet()
        updated.add(sessionId.toString())
        prefs.edit().putStringSet(KEY_PENDING_RENAMES, updated).apply()
    }

    fun removePendingRename(sessionId: Long) {
        val updated = getPendingRenameSet()
        updated.remove(sessionId.toString())
        prefs.edit().putStringSet(KEY_PENDING_RENAMES, updated).apply()
    }

    fun getPendingRenames(): Set<Long> {
        return getPendingRenameSet()
            .mapNotNull { it.toLongOrNull() }
            .toSet()
    }

    private fun getPendingRenameSet(): MutableSet<String> {
        val stored = prefs.getStringSet(KEY_PENDING_RENAMES, emptySet()) ?: emptySet()
        return stored.toMutableSet()
    }

    private companion object {
        const val PREFS_NAME = "tracking_prefs"
        const val KEY_ACTIVE_SESSION_ID = "active_session_id"
        const val KEY_SYNC_INTERVAL_MS = "sync_interval_ms"
        const val KEY_GPS_UPDATE_INTERVAL_MS = "gps_update_interval_ms"
        const val KEY_GPS_SESSION_TYPE_ID = "gps_session_type_id"
        const val KEY_GPS_LOCATION_TYPE_ID = "gps_location_type_id"
        const val KEY_GPS_SESSION_TYPES_JSON = "gps_session_types_json"
        const val KEY_GPS_LOCATION_TYPES_JSON = "gps_location_types_json"
        const val KEY_PACE_FAST_MAX = "pace_fast_max"
        const val KEY_PACE_MODERATE_MAX = "pace_moderate_max"
        const val KEY_PACE_EASY_MAX = "pace_easy_max"
        const val KEY_PENDING_RENAMES = "pending_session_renames"
        const val DEFAULT_SYNC_INTERVAL_MS = 15000L
        const val DEFAULT_GPS_UPDATE_INTERVAL_MS = 2000L
        const val DEFAULT_PACE_FAST_MAX = 5.5
        const val DEFAULT_PACE_MODERATE_MAX = 7.0
        const val DEFAULT_PACE_EASY_MAX = 8.5
    }
}
