package ee.taltech.gmapapp25f

enum class TrackingActionType {
    CHECKPOINT,
    WAYPOINT
}

data class TrackingAction(
    val type: TrackingActionType,
    val actionId: Long?,
    val sessionId: Long?,
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long
)
