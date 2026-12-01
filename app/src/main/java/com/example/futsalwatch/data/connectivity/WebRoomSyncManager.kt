package com.example.futsalwatch.data.connectivity

import android.util.Log
import com.example.futsalwatch.data.model.EventType
import com.example.futsalwatch.data.model.GpsPoint
import com.example.futsalwatch.data.model.MatchEvent
import com.example.futsalwatch.data.model.MatchSettings
import com.example.futsalwatch.data.model.Player
import com.example.futsalwatch.data.model.PlayerRoute
import com.example.futsalwatch.data.model.Team
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class RemoteRoomDto(
    val code: String = "",
    val settings: MatchSettings = MatchSettings(),
    val players: List<Player> = emptyList(),
    val teams: List<Team> = emptyList(),
    val elapsedTimeSeconds: Int = 0,
    val isTimerRunning: Boolean = false,
    val syncRequestId: Int = 0,
    val eventLogs: List<MatchEvent> = emptyList(),
    val gpsRoutes: Map<String, PlayerRoute> = emptyMap()
)

@Serializable
private data class TelemetryRequestDto(
    val playerId: String,
    val distanceMeters: Double? = null,
    val currentHeartRate: Int? = null,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val maxSpeedMps: Float? = null,
    val points: List<GpsPoint>? = null,
    val deviceName: String? = null,
    val watchSource: String = "WEAR_OS"
)

@Serializable
private data class EventRequestDto(
    val playerId: String,
    val type: String,
    val assistPlayerId: String? = null
)

@Serializable
private data class TimerRequestDto(val action: String)

@Serializable
private data class CreateRoomRequestDto(
    val hostName: String,
    val totalPlayers: Int,
    val teamCount: Int,
    val gameDurationMinutes: Int,
    val isRandomAssignment: Boolean
)

@Serializable
private data class AssignTeamRequestDto(
    val playerId: String,
    val targetTeamId: String
)

/**
 * Bridges Galaxy Watch (via Android Phone) <-> Render Web Server Room API.
 * Uses standard HttpURLConnection so no extra networking library is required.
 */
class WebRoomSyncManager {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    suspend fun createRoom(
        baseUrl: String,
        hostName: String,
        totalPlayers: Int,
        teamCount: Int,
        gameDurationMinutes: Int,
        isRandomAssignment: Boolean
    ): Result<RemoteRoomDto> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("${baseUrl.trimEnd('/')}/api/rooms")
            val payload = json.encodeToString(
                CreateRoomRequestDto(
                    hostName = hostName.ifBlank { "방장" },
                    totalPlayers = totalPlayers,
                    teamCount = teamCount,
                    gameDurationMinutes = gameDurationMinutes,
                    isRandomAssignment = isRandomAssignment
                )
            )
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                throw IllegalStateException("방 생성 실패 ($code): $err")
            }
            conn.disconnect()
            json.decodeFromString<RemoteRoomDto>(body)
        }
    }

    suspend fun fetchRoom(baseUrl: String, roomCode: String): Result<RemoteRoomDto> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = URL("${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                }
                val code = conn.responseCode
                val body = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else {
                    val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                    throw IllegalStateException("방 연결 실패 ($code): $err")
                }
                conn.disconnect()
                json.decodeFromString<RemoteRoomDto>(body)
            }
        }

    suspend fun sendTimerAction(baseUrl: String, roomCode: String, action: String) {
        postJson(
            "${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/timer",
            json.encodeToString(TimerRequestDto(action))
        )
    }

    suspend fun sendEvent(
        baseUrl: String,
        roomCode: String,
        playerId: String,
        type: EventType,
        assistPlayerId: String? = null
    ) {
        postJson(
            "${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/events",
            json.encodeToString(EventRequestDto(playerId, type.name, assistPlayerId))
        )
    }

    suspend fun sendUndo(baseUrl: String, roomCode: String) {
        postJson("${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/events/undo", "{}")
    }

    suspend fun sendRequestSync(baseUrl: String, roomCode: String) {
        postJson("${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/request-sync", "{}")
    }

    suspend fun sendAssignTeam(baseUrl: String, roomCode: String, playerId: String, targetTeamId: String) {
        postJson(
            "${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/teams/assign",
            json.encodeToString(AssignTeamRequestDto(playerId, targetTeamId))
        )
    }

    suspend fun sendShuffleTeams(baseUrl: String, roomCode: String) {
        postJson("${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/teams/shuffle", "{}")
    }

    suspend fun sendTelemetry(
        baseUrl: String,
        roomCode: String,
        playerId: String,
        distanceMeters: Double? = null,
        currentHeartRate: Int? = null,
        avgHeartRate: Int? = null,
        maxHeartRate: Int? = null,
        maxSpeedMps: Float? = null,
        points: List<GpsPoint>? = null,
        deviceName: String? = null
    ) {
        val dto = TelemetryRequestDto(
            playerId = playerId,
            distanceMeters = distanceMeters,
            currentHeartRate = currentHeartRate,
            avgHeartRate = avgHeartRate,
            maxHeartRate = maxHeartRate,
            maxSpeedMps = maxSpeedMps,
            points = points,
            deviceName = deviceName
        )
        postJson(
            "${baseUrl.trimEnd('/')}/api/rooms/${roomCode.uppercase()}/telemetry",
            json.encodeToString(dto)
        )
    }

    private suspend fun postJson(endpoint: String, payload: String) = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            if (code !in 200..299) {
                Log.w("WebRoomSync", "POST $endpoint returned $code")
            }
            conn.disconnect()
        } catch (e: Exception) {
            Log.e("WebRoomSync", "POST $endpoint failed", e)
        }
    }
}
