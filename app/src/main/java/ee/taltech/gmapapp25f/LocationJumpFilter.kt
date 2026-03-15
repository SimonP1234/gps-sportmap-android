package ee.taltech.gmapapp25f

import android.location.Location
import kotlin.math.max

class LocationJumpFilter(

    private val maxJumpMeters: Double = 150.0,

    private val maxJumpWindowMs: Long = 10_000L,

    private val maxSpeedMps: Double = 12.0
) {
    private var lastLocation: Location? = null
    private var lastTimestampMs: Long? = null

    /**
     * Returns true if the location should be accepted,
     * false if it looks like a GPS jump.
     */
    fun shouldAccept(location: Location, timestampMs: Long): Boolean {
        val prevLocation = lastLocation
        val prevTimestamp = lastTimestampMs

        // First location is always accepted
        if (prevLocation == null || prevTimestamp == null) {
            lastLocation = location
            lastTimestampMs = timestampMs
            return true
        }

        val deltaMs = timestampMs - prevTimestamp

        // Reject non-forward or zero timestamps
        if (deltaMs <= 0L) {
            return false
        }

        val deltaSeconds = deltaMs / 1000.0

        val distanceMeters = location.distanceTo(prevLocation).toDouble()

        // Protect against division by zero
        val speedMps = if (deltaSeconds > 0.0) {
            distanceMeters / deltaSeconds
        } else {
            Double.POSITIVE_INFINITY
        }

        val isJump =
            deltaMs <= maxJumpWindowMs &&
                    (
                            distanceMeters > maxJumpMeters ||
                                    speedMps > maxSpeedMps
                            )

        // Only update state if accepted
        if (!isJump) {
            lastLocation = location
            lastTimestampMs = timestampMs
        }

        return !isJump
    }

    fun reset() {
        lastLocation = null
        lastTimestampMs = null
    }
}
