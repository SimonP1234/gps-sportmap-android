package ee.taltech.gmapapp25f

data class JwtResponse(
    val token: String,
    val status: String,
    val firstName: String,
    val lastName: String
)

data class GpsSessionType(
    val id: String,
    val name: String,
    val description: String
)

data class GpsLocationType(
    val id: String,
    val name: String,
    val description: String
)

data class GpsSessionCreateRequest(
    val name: String,
    val description: String,
    val gpsSessionTypeId: String,
    val recordedAt: String?
)

data class GpsSessionView(
    val id: String,
    val name: String?,
    val description: String?,
    val recordedAt: String?,
    val paceMin: Double,
    val paceMax: Double,
    val gpsSessionType: String?
)

data class GpsSessionUpdateRequest(
    val id: String,
    val name: String,
    val description: String,
    val recordedAt: String,
    val paceMin: Double,
    val paceMax: Double,
    val gpsSessionTypeId: String
)

data class GpsLocationCreateRequest(
    val recordedAt: String,
    val latitude: Double,
    val longitude: Double,
    val gpsLocationTypeId: String
)

data class GpsLocationBulkResponse(
    val locationsAdded: Int,
    val locationsReceived: Int,
    val gpsSessionId: String?
)
