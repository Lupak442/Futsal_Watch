package com.example.futsalwatch.wear

import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class RoomSummaryDto(
    val code: String = "",
    val hostName: String = "방장",
    val playerCount: Int = 0,
    val teamCount: Int = 2,
    val elapsedTimeSeconds: Int = 0,
    val isMatchFinished: Boolean = false
)

@Serializable
private data class RecentRoomsResponseDto(
    val rooms: List<RoomSummaryDto> = emptyList()
)

@Serializable
data class RemoteRoomDto(
    val code: String = "",
    val settings: MatchSettings = MatchSettings(),
    val players: List<Player> = emptyList(),
    val teams: List<Team> = emptyList(),
    val elapsedTimeSeconds: Int = 0,
    val isTimerRunning: Boolean = false,
    val isMatchFinished: Boolean = false,
    val syncRequestId: Int = 0
)

@Serializable
private data class TimerBody(val action: String)

@Serializable
private data class EventBody(
    val playerId: String,
    val type: String,
    val assistPlayerId: String? = null
)

@Serializable
private data class TelemetryBody(
    val playerId: String,
    val distanceMeters: Double,
    val currentHeartRate: Int,
    val avgHeartRate: Int,
    val maxHeartRate: Int,
    val maxSpeedMps: Float,
    val points: List<GpsPoint>? = null,
    val deviceName: String = Build.MODEL,
    val watchSource: String = "WEAR_OS"
)

/**
 * Direct Watch -> Render HTTPS client.
 * Requires NO companion phone app: Wear OS automatically routes HTTPS over Bluetooth-tethered internet or Wi-Fi/LTE.
 */
class DirectWebClient(
    private val baseUrl: String = "https://futsal-watch.onrender.com"
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    suspend fun fetchRecentRooms(): Result<List<RoomSummaryDto>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = getText("$baseUrl/api/rooms", timeoutMs = 12000)
            json.decodeFromString<RecentRoomsResponseDto>(body).rooms
        }
    }

    suspend fun fetchRoom(code: String): Result<RemoteRoomDto> = withContext(Dispatchers.IO) {
        runCatching {
            val body = getText("$baseUrl/api/rooms/${code.uppercase()}", timeoutMs = 8000)
            json.decodeFromString<RemoteRoomDto>(body)
        }
    }

    suspend fun sendTimer(code: String, action: String) {
        postJson("$baseUrl/api/rooms/${code.uppercase()}/timer", json.encodeToString(TimerBody(action)))
    }

    suspend fun sendEvent(code: String, playerId: String, type: String, assistPlayerId: String? = null) {
        postJson(
            "$baseUrl/api/rooms/${code.uppercase()}/events",
            json.encodeToString(EventBody(playerId, type, assistPlayerId))
        )
    }

    suspend fun sendUndo(code: String) {
        postJson("$baseUrl/api/rooms/${code.uppercase()}/events/undo", "{}")
    }

    suspend fun sendTelemetry(
        code: String,
        playerId: String,
        snap: LiveTrackingSnapshot,
        points: List<GpsPoint>
    ): Boolean {
        val dto = TelemetryBody(
            playerId = playerId,
            distanceMeters = snap.distanceMeters,
            currentHeartRate = snap.currentHeartRate,
            avgHeartRate = snap.avgHeartRate,
            maxHeartRate = snap.maxHeartRate,
            maxSpeedMps = snap.maxSpeedMps,
            points = points.ifEmpty { null }
        )
        return postJson("$baseUrl/api/rooms/${code.uppercase()}/telemetry", json.encodeToString(dto))
    }

    private fun getText(urlStr: String, timeoutMs: Int): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
        }
        val code = conn.responseCode
        val text = if (code in 200..299) {
            conn.inputStream.bufferedReader().use { it.readText() }
        } else {
            throw IllegalStateException("HTTP $code")
        }
        conn.disconnect()
        return text
    }

    private suspend fun postJson(urlStr: String, payload: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val ok = conn.responseCode in 200..299
            conn.disconnect()
            ok
        } catch (e: Exception) {
            Log.e("DirectWebClient", "POST $urlStr failed", e)
            false
        }
    }
}
