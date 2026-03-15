package ee.taltech.gmapapp25f

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class BackendApi(
    private val baseUrl: String,
    private val authStore: AuthStore
) {
    private val tag = "BackendApi"
    suspend fun login(email: String, password: String): JwtResponse =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("email", email)
                .put("password", password)
            val response = request(
                method = "POST",
                path = "/api/v1/Account/Login",
                body = payload.toString(),
                requiresAuth = false
            )
            parseJwtResponse(response.body)
        }

    suspend fun register(
        email: String,
        password: String,
        firstName: String,
        lastName: String
    ): JwtResponse = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("email", email)
            .put("password", password)
            .put("firstName", firstName)
            .put("lastName", lastName)
        val response = request(
            method = "POST",
            path = "/api/v1/Account/Register",
            body = payload.toString(),
            requiresAuth = false
        )
        parseJwtResponse(response.body)
    }

    suspend fun getGpsSessionTypes(): Pair<List<GpsSessionType>, String> =
        withContext(Dispatchers.IO) {
            val response = request(
                method = "GET",
                path = "/api/v1/GpsSessionTypes",
                body = null,
                requiresAuth = true
            )
            val types = parseSessionTypes(response.body)
            types to response.body
        }

    suspend fun getGpsLocationTypes(): Pair<List<GpsLocationType>, String> =
        withContext(Dispatchers.IO) {
            val response = request(
                method = "GET",
                path = "/api/v1/GpsLocationTypes",
                body = null,
                requiresAuth = true
            )
            val types = parseLocationTypes(response.body)
            types to response.body
        }

    suspend fun createSession(request: GpsSessionCreateRequest): String =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("name", request.name)
                .put("description", request.description)
                .put("gpsSessionTypeId", request.gpsSessionTypeId)
            if (request.recordedAt != null) {
                payload.put("recordedAt", request.recordedAt)
            }
            val response = request(
                method = "POST",
                path = "/api/v1/GpsSessions",
                body = payload.toString(),
                requiresAuth = true
            )
            val json = JSONObject(response.body)
            json.getString("id")
        }

    suspend fun getSession(sessionId: String): GpsSessionView =
        withContext(Dispatchers.IO) {
            val response = request(
                method = "GET",
                path = "/api/v1/GpsSessions/$sessionId",
                body = null,
                requiresAuth = true
            )
            parseSessionView(response.body)
        }

    suspend fun updateSession(sessionId: String, request: GpsSessionUpdateRequest) =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("id", request.id)
                .put("name", request.name)
                .put("description", request.description)
                .put("recordedAt", request.recordedAt)
                .put("paceMin", request.paceMin)
                .put("paceMax", request.paceMax)
                .put("gpsSessionTypeId", request.gpsSessionTypeId)
            request(
                method = "PUT",
                path = "/api/v1/GpsSessions/$sessionId",
                body = payload.toString(),
                requiresAuth = true
            )
        }

    suspend fun createLocationsBulk(
        gpsSessionId: String,
        locations: List<GpsLocationCreateRequest>
    ): GpsLocationBulkResponse = withContext(Dispatchers.IO) {
        val array = JSONArray()
        locations.forEach { location ->
            val item = JSONObject()
                .put("recordedAt", location.recordedAt)
                .put("latitude", location.latitude)
                .put("longitude", location.longitude)
                .put("gpsLocationTypeId", location.gpsLocationTypeId)
            array.put(item)
        }
        val response = request(
            method = "POST",
            path = "/api/v1/GpsLocations/bulk/$gpsSessionId",
            body = array.toString(),
            requiresAuth = true
        )
        parseBulkResponse(response.body)
    }

    private fun parseJwtResponse(body: String): JwtResponse {
        val json = JSONObject(body)
        return JwtResponse(
            token = json.getString("token"),
            status = json.optString("status", ""),
            firstName = json.optString("firstName", ""),
            lastName = json.optString("lastName", "")
        )
    }

    private fun parseSessionTypes(body: String): List<GpsSessionType> {
        val array = JSONArray(body)
        val items = ArrayList<GpsSessionType>(array.length())
        for (index in 0 until array.length()) {
            val json = array.getJSONObject(index)
            items.add(
                GpsSessionType(
                    id = json.getString("id"),
                    name = json.getString("name"),
                    description = json.getString("description")
                )
            )
        }
        return items
    }

    private fun parseSessionView(body: String): GpsSessionView {
        val json = JSONObject(body)
        return GpsSessionView(
            id = json.getString("id"),
            name = json.optString("name", null),
            description = json.optString("description", null),
            recordedAt = json.optString("recordedAt", null),
            paceMin = json.optDouble("paceMin", 0.0),
            paceMax = json.optDouble("paceMax", 0.0),
            gpsSessionType = json.optString("gpsSessionType", null)
        )
    }

    private fun parseLocationTypes(body: String): List<GpsLocationType> {
        val array = JSONArray(body)
        val items = ArrayList<GpsLocationType>(array.length())
        for (index in 0 until array.length()) {
            val json = array.getJSONObject(index)
            items.add(
                GpsLocationType(
                    id = json.getString("id"),
                    name = json.getString("name"),
                    description = json.getString("description")
                )
            )
        }
        return items
    }

    private fun parseBulkResponse(body: String): GpsLocationBulkResponse {
        val json = JSONObject(body)
        return GpsLocationBulkResponse(
            locationsAdded = json.optInt("locationsAdded", 0),
            locationsReceived = json.optInt("locationsReceived", 0),
            gpsSessionId = json.optString("gpsSessionId", null)
        )
    }

    private fun request(
        method: String,
        path: String,
        body: String?,
        requiresAuth: Boolean
    ): HttpResult {
        val url = URL(baseUrl.trimEnd('/') + path)
        val connection = url.openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
        }
        if (requiresAuth) {
            val token = authStore.getToken()
            if (token.isNullOrBlank()) {
                throw ApiException(401, "Missing auth token.")
            }
            connection.setRequestProperty("Authorization", "Bearer $token")
        }
        if (body != null) {
            BufferedOutputStream(connection.outputStream).use { output ->
                output.write(body.toByteArray(Charsets.UTF_8))
            }
        }
        val responseCode = connection.responseCode
        val responseBody = try {
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            connection.disconnect()
        }
        Log.d(tag, "HTTP $method $path -> $responseCode")
        if (responseCode !in 200..299) {
            val preview = if (responseBody.length > 500) {
                responseBody.take(500) + "..."
            } else {
                responseBody
            }
            Log.e(tag, "HTTP error $responseCode for $method $path: $preview")
            throw ApiException(responseCode, responseBody.ifBlank { "Request failed." })
        }
        return HttpResult(responseCode, responseBody)
    }
}

data class HttpResult(val code: Int, val body: String)

class ApiException(val code: Int, message: String) : IOException(message)
