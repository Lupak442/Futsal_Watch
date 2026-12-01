package com.example.futsalwatch.wear

import kotlinx.serialization.Serializable

@Serializable
enum class MessageType {
    SYNC_STATE,
    RECORD_EVENT,
    UNDO_EVENT,
    TIMER_TOGGLE,
    REQUEST_SYNC,
    UPDATE_DISTANCE,
    UPDATE_TELEMETRY,
    UPDATE_GPS_PATH,
    PING
}

@Serializable
data class WearableMessage(
    val type: MessageType,
    val payloadJson: String
)

@Serializable
data class WatchTelemetry(
    val playerId: String,
    val distanceMeters: Double,
    val currentHeartRate: Int,
    val avgHeartRate: Int,
    val maxHeartRate: Int,
    val maxSpeedMps: Float = 0f
)

@Serializable
data class Player(
    val id: String,
    val name: String,
    val teamId: String? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val mistakes: Int = 0,
    val posts: Int = 0,
    val distanceMeters: Double = 0.0,
    val currentHeartRate: Int = 0,
    val avgHeartRate: Int = 0,
    val maxHeartRate: Int = 0,
    val isConnectedWatch: Boolean = false
)

@Serializable
data class Team(
    val id: String,
    val name: String,
    val colorHex: String,
    val playerIds: List<String> = emptyList()
)

@Serializable
data class MatchSettings(
    val totalPlayers: Int = 10,
    val teamCount: Int = 2,
    val gameDurationMinutes: Int = 15,
    val isRandomAssignment: Boolean = true,
    val currentQuarter: Int = 1
)

@Serializable
data class GpsPoint(
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long,
    val speed: Float = 0f
)

@Serializable
data class MatchState(
    val settings: MatchSettings = MatchSettings(),
    val players: List<Player> = emptyList(),
    val teams: List<Team> = emptyList(),
    val elapsedTimeSeconds: Int = 0,
    val isTimerRunning: Boolean = false,
    val watchWearerPlayerId: String = "p_0",
    val roomCode: String = "",
    val syncRequestId: Int = 0
)
