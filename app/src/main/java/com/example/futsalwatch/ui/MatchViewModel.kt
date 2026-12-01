package com.example.futsalwatch.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.futsalwatch.data.connectivity.LocationTracker
import com.example.futsalwatch.data.connectivity.NearbySyncManager
import com.example.futsalwatch.data.connectivity.WearableEvent
import com.example.futsalwatch.data.connectivity.WearableSyncManager
import com.example.futsalwatch.data.connectivity.WebRoomSyncManager
import com.example.futsalwatch.data.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class MatchViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MatchState())
    val uiState: StateFlow<MatchState> = _uiState.asStateFlow()

    private val wearableSyncManager = WearableSyncManager(application)
    private val locationTracker = LocationTracker(application)
    private val nearbySyncManager = NearbySyncManager(application)
    private val webRoomSyncManager = WebRoomSyncManager()

    private var timerJob: Job? = null
    private var webPollJob: Job? = null

    private val json = Json { ignoreUnknownKeys = true }

    init {
        val sampleNames = listOf("손흥민", "이강인", "김민재", "황희찬", "박지성", "조규성", "황인범", "설영우", "이재성", "김영권")
        val initialPlayers = sampleNames.mapIndexed { index, name ->
            Player(id = "p_$index", name = name)
        }
        _uiState.update { it.copy(players = initialPlayers) }

        generateTeams()
        listenToWearableEvents()
        listenToNearbyEvents()
        listenToLocationUpdates()
        startStateBroadcast()
        checkConnectedDevices()
    }

    // --- Render Web Room Bridge ---

    fun createAndConnectWebRoom(
        baseUrl: String,
        hostName: String,
        totalPlayers: Int,
        teamCount: Int,
        durationMin: Int,
        isRandom: Boolean
    ) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        if (cleanUrl.isBlank()) {
            _uiState.update { it.copy(webSyncError = "서버 주소를 입력해 주세요.") }
            return
        }
        _uiState.update { it.copy(serverBaseUrl = cleanUrl, webSyncError = "방 생성 중... (무료 서버 슬립 시 최대 30초 소요)") }

        viewModelScope.launch {
            val res = webRoomSyncManager.createRoom(
                baseUrl = cleanUrl,
                hostName = hostName,
                totalPlayers = totalPlayers,
                teamCount = teamCount,
                gameDurationMinutes = durationMin,
                isRandomAssignment = isRandom
            )
            res.onSuccess { created ->
                _uiState.update { state ->
                    state.copy(
                        isWebConnected = true,
                        webSyncError = null,
                        roomCode = created.code,
                        settings = created.settings,
                        players = created.players,
                        teams = created.teams,
                        elapsedTimeSeconds = created.elapsedTimeSeconds,
                        isTimerRunning = created.isTimerRunning,
                        eventLogs = created.eventLogs,
                        gpsRoutes = created.gpsRoutes,
                        watchWearerPlayerId = created.players.firstOrNull()?.id ?: "p_0"
                    )
                }
                connectWebRoom(cleanUrl, created.code)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isWebConnected = false,
                        webSyncError = err.message ?: "방 생성 실패"
                    )
                }
            }
        }
    }

    fun connectWebRoom(baseUrl: String, code: String) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        val cleanCode = code.trim().uppercase()
        if (cleanUrl.isBlank() || cleanCode.length < 4) {
            _uiState.update { it.copy(webSyncError = "서버 주소와 4자리 방 코드를 입력해 주세요.") }
            return
        }

        webPollJob?.cancel()
        _uiState.update {
            it.copy(
                serverBaseUrl = cleanUrl,
                roomCode = cleanCode,
                webSyncError = null
            )
        }

        webPollJob = viewModelScope.launch {
            while (true) {
                val res = webRoomSyncManager.fetchRoom(cleanUrl, cleanCode)
                res.onSuccess { remote ->
                    _uiState.update { state ->
                        val wearerExists = remote.players.any { it.id == state.watchWearerPlayerId }
                        val resolvedWearer = if (wearerExists) state.watchWearerPlayerId else (remote.players.firstOrNull()?.id ?: "p_0")
                        state.copy(
                            isWebConnected = true,
                            webSyncError = null,
                            roomCode = remote.code.ifBlank { cleanCode },
                            settings = remote.settings,
                            players = remote.players,
                            teams = remote.teams,
                            elapsedTimeSeconds = remote.elapsedTimeSeconds,
                            isTimerRunning = remote.isTimerRunning,
                            syncRequestId = remote.syncRequestId,
                            eventLogs = remote.eventLogs,
                            gpsRoutes = remote.gpsRoutes,
                            watchWearerPlayerId = resolvedWearer
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isWebConnected = false,
                            webSyncError = err.message ?: "웹 서버 연결 실패"
                        )
                    }
                }
                delay(2000L)
            }
        }
    }

    fun disconnectWebRoom() {
        webPollJob?.cancel()
        webPollJob = null
        _uiState.update {
            it.copy(
                isWebConnected = false,
                roomCode = "",
                webSyncError = null
            )
        }
    }

    fun requestWatchSyncNow() {
        wearableSyncManager.requestWatchSync()
        val state = _uiState.value
        if (state.isWebConnected && state.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendRequestSync(state.serverBaseUrl, state.roomCode)
            }
        }
    }

    private fun checkConnectedDevices() {
        viewModelScope.launch {
            while (true) {
                try {
                    val deviceNames = wearableSyncManager.getConnectedDeviceNames()
                    _uiState.update { state ->
                        state.copy(
                            connectedDeviceNames = deviceNames,
                            connectedDeviceCount = deviceNames.size
                        )
                    }
                } catch (_: Exception) {}
                delay(3000L)
            }
        }
    }

    private fun startStateBroadcast() {
        viewModelScope.launch {
            var lastSentJson = ""
            _uiState.collect { state ->
                try {
                    // Send lightweight DTO (no GPS routes/event logs) to avoid flooding Bluetooth
                    val payload = WatchSyncPayload(
                        settings = state.settings,
                        players = state.players,
                        teams = state.teams,
                        elapsedTimeSeconds = state.elapsedTimeSeconds,
                        isTimerRunning = state.isTimerRunning,
                        watchWearerPlayerId = state.watchWearerPlayerId,
                        roomCode = state.roomCode,
                        syncRequestId = state.syncRequestId
                    )
                    val stateJson = json.encodeToString(payload)
                    if (stateJson != lastSentJson) {
                        lastSentJson = stateJson
                        wearableSyncManager.broadcastMatchState(stateJson)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun listenToWearableEvents() {
        viewModelScope.launch {
            wearableSyncManager.events.collect { event ->
                val state = _uiState.value
                when (event) {
                    is WearableEvent.EventRecorded -> {
                        recordEvent(event.playerId, event.eventType, event.assistPlayerId)
                    }
                    is WearableEvent.UndoRequested -> {
                        undoLastEvent()
                    }
                    is WearableEvent.TimerToggled -> {
                        when (event.action) {
                            "START" -> startMatchTimer()
                            "PAUSE" -> pauseMatchTimer()
                            else -> if (state.isTimerRunning) pauseMatchTimer() else startMatchTimer()
                        }
                    }
                    is WearableEvent.DistanceUpdated -> {
                        updatePlayerDistance(event.playerId, event.distanceMeters)
                        if (state.isWebConnected && state.roomCode.isNotBlank()) {
                            webRoomSyncManager.sendTelemetry(
                                baseUrl = state.serverBaseUrl,
                                roomCode = state.roomCode,
                                playerId = event.playerId,
                                distanceMeters = event.distanceMeters,
                                deviceName = state.connectedDeviceNames.firstOrNull()
                            )
                        }
                    }
                    is WearableEvent.TelemetryUpdated -> {
                        val t = event.telemetry
                        updatePlayerTelemetry(t)
                        if (state.isWebConnected && state.roomCode.isNotBlank()) {
                            webRoomSyncManager.sendTelemetry(
                                baseUrl = state.serverBaseUrl,
                                roomCode = state.roomCode,
                                playerId = t.playerId,
                                distanceMeters = t.distanceMeters,
                                currentHeartRate = t.currentHeartRate,
                                avgHeartRate = t.avgHeartRate,
                                maxHeartRate = t.maxHeartRate,
                                maxSpeedMps = t.maxSpeedMps,
                                deviceName = state.connectedDeviceNames.firstOrNull()
                            )
                        }
                    }
                    is WearableEvent.GpsPathReceived -> {
                        updatePlayerGpsRoute(event.playerId, event.points)
                        if (state.isWebConnected && state.roomCode.isNotBlank()) {
                            webRoomSyncManager.sendTelemetry(
                                baseUrl = state.serverBaseUrl,
                                roomCode = state.roomCode,
                                playerId = event.playerId,
                                points = event.points,
                                deviceName = state.connectedDeviceNames.firstOrNull()
                            )
                        }
                    }
                    is WearableEvent.DeviceConnected -> {
                        _uiState.update { it.copy(connectedDeviceCount = it.connectedDeviceCount + 1) }
                    }
                }
            }
        }
    }

    private fun listenToNearbyEvents() {
        viewModelScope.launch {
            nearbySyncManager.p2pDistanceUpdates.collect { (name, dist) ->
                val matchingPlayer = _uiState.value.players.find { it.name == name }
                if (matchingPlayer != null) {
                    updatePlayerDistance(matchingPlayer.id, dist)
                } else {
                    val newP = Player(id = UUID.randomUUID().toString(), name = name, distanceMeters = dist)
                    _uiState.update { state -> state.copy(players = state.players + newP) }
                }
            }
        }
    }

    private fun listenToLocationUpdates() {
        viewModelScope.launch {
            locationTracker.currentPoints.collect { points ->
                // Only use phone GPS when no physical Wear OS watch is connected
                if (points.isNotEmpty() && _uiState.value.connectedDeviceCount == 0) {
                    val wearerId = _uiState.value.watchWearerPlayerId
                    updatePlayerGpsRoute(wearerId, points)
                }
            }
        }
        viewModelScope.launch {
            locationTracker.totalDistanceMeters.collect { distance ->
                if (_uiState.value.connectedDeviceCount == 0) {
                    val wearerId = _uiState.value.watchWearerPlayerId
                    updatePlayerDistance(wearerId, distance)
                }
            }
        }
    }

    // --- Settings & Team Management ---

    fun updateSettings(totalPlayers: Int, teamCount: Int, durationMin: Int, isRandom: Boolean) {
        _uiState.update { state ->
            val updatedSettings = state.settings.copy(
                totalPlayers = totalPlayers,
                teamCount = teamCount,
                gameDurationMinutes = durationMin,
                isRandomAssignment = isRandom
            )
            state.copy(settings = updatedSettings)
        }
        generateTeams()
    }

    fun addPlayer(name: String) {
        if (name.isBlank()) return
        val newP = Player(id = "p_${UUID.randomUUID().toString().take(6)}", name = name)
        _uiState.update { it.copy(players = it.players + newP) }
        generateTeams()
    }

    fun removePlayer(playerId: String) {
        _uiState.update { it.copy(players = it.players.filterNot { p -> p.id == playerId }) }
        generateTeams()
    }

    fun generateTeams() {
        val currentState = _uiState.value
        if (currentState.isWebConnected && currentState.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendShuffleTeams(currentState.serverBaseUrl, currentState.roomCode)
            }
        }
        val players = currentState.players
        val teamCount = currentState.settings.teamCount.coerceAtLeast(2)
        val colors = listOf("#10B981", "#3B82F6", "#F59E0B", "#EC4899", "#8B5CF6")
        val teamNames = listOf("A팀 (그린)", "B팀 (블루)", "C팀 (옐로우)", "D팀 (핑크)", "E팀 (퍼플)")

        val shuffled = if (currentState.settings.isRandomAssignment) players.shuffled() else players

        val newTeams = (0 until teamCount).map { i ->
            Team(
                id = "team_$i",
                name = teamNames.getOrElse(i) { "${i + 1}팀" },
                colorHex = colors.getOrElse(i) { "#9CA3AF" },
                playerIds = mutableListOf()
            )
        }.toMutableList()

        val updatedPlayers = shuffled.mapIndexed { index, player ->
            val assignedTeamIndex = index % teamCount
            val team = newTeams[assignedTeamIndex]
            (team.playerIds as MutableList<String>).add(player.id)
            player.copy(teamId = team.id)
        }

        _uiState.update { it.copy(players = updatedPlayers, teams = newTeams) }
    }

    fun setWatchWearerPlayer(playerId: String) {
        _uiState.update { state -> state.copy(watchWearerPlayerId = playerId) }
    }

    fun manualAssignPlayerToTeam(playerId: String, targetTeamId: String) {
        val cur = _uiState.value
        if (cur.isWebConnected && cur.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendAssignTeam(cur.serverBaseUrl, cur.roomCode, playerId, targetTeamId)
            }
        }
        _uiState.update { state ->
            val updatedPlayers = state.players.map { p ->
                if (p.id == playerId) p.copy(teamId = targetTeamId) else p
            }
            val updatedTeams = state.teams.map { t ->
                val pIds = updatedPlayers.filter { it.teamId == t.id }.map { it.id }
                t.copy(playerIds = pIds)
            }
            state.copy(players = updatedPlayers, teams = updatedTeams)
        }
    }

    // --- Timer Controls ---

    fun startMatchTimer() {
        val state = _uiState.value
        if (state.isWebConnected && state.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendTimerAction(state.serverBaseUrl, state.roomCode, "START")
            }
            _uiState.update { it.copy(isTimerRunning = true) }
            return
        }
        if (state.isTimerRunning) return
        _uiState.update { it.copy(isTimerRunning = true) }
        if (state.connectedDeviceCount == 0) locationTracker.startTracking()
        nearbySyncManager.startAdvertisingHost("FutsalHost")

        timerJob = viewModelScope.launch {
            while (_uiState.value.isTimerRunning) {
                delay(1000L)
                _uiState.update { it.copy(elapsedTimeSeconds = it.elapsedTimeSeconds + 1) }
            }
        }
    }

    fun pauseMatchTimer() {
        val state = _uiState.value
        if (state.isWebConnected && state.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendTimerAction(state.serverBaseUrl, state.roomCode, "PAUSE")
            }
        }
        _uiState.update { it.copy(isTimerRunning = false) }
        timerJob?.cancel()
        locationTracker.stopTracking()
    }

    fun resetMatchTimer() {
        val state = _uiState.value
        if (state.isWebConnected && state.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendTimerAction(state.serverBaseUrl, state.roomCode, "RESET")
            }
        }
        pauseMatchTimer()
        locationTracker.reset()
        _uiState.update {
            it.copy(
                elapsedTimeSeconds = 0,
                eventLogs = emptyList(),
                gpsRoutes = emptyMap(),
                players = it.players.map { p ->
                    p.copy(
                        goals = 0,
                        assists = 0,
                        mistakes = 0,
                        posts = 0,
                        distanceMeters = 0.0,
                        currentHeartRate = 0,
                        avgHeartRate = 0,
                        maxHeartRate = 0
                    )
                }
            )
        }
    }

    // --- Event & Stat Logging ---

    fun recordEvent(playerId: String, type: EventType, assistPlayerId: String? = null) {
        val state = _uiState.value
        if (state.isWebConnected && state.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendEvent(state.serverBaseUrl, state.roomCode, playerId, type, assistPlayerId)
            }
        }

        val player = state.players.find { it.id == playerId } ?: return
        val assistPlayer = if (type == EventType.GOAL && !assistPlayerId.isNullOrBlank() && assistPlayerId != playerId) {
            state.players.find { it.id == assistPlayerId }
        } else null

        val event = MatchEvent(
            id = UUID.randomUUID().toString(),
            timestampSec = state.elapsedTimeSeconds.toLong(),
            quarter = state.settings.currentQuarter,
            playerId = player.id,
            playerName = player.name,
            teamId = player.teamId ?: "team_0",
            type = type,
            assistPlayerId = assistPlayer?.id,
            assistPlayerName = assistPlayer?.name
        )

        _uiState.update { cur ->
            val updatedPlayers = cur.players.map { p ->
                var updated = p
                if (p.id == playerId) {
                    updated = when (type) {
                        EventType.GOAL -> updated.copy(goals = updated.goals + 1)
                        EventType.ASSIST -> updated.copy(assists = updated.assists + 1)
                        EventType.MISTAKE -> updated.copy(mistakes = updated.mistakes + 1)
                        EventType.POST -> updated.copy(posts = updated.posts + 1)
                    }
                }
                if (assistPlayer != null && p.id == assistPlayer.id) {
                    updated = updated.copy(assists = updated.assists + 1)
                }
                updated
            }
            cur.copy(
                players = updatedPlayers,
                eventLogs = listOf(event) + cur.eventLogs
            )
        }
    }

    fun undoLastEvent() {
        val state = _uiState.value
        if (state.isWebConnected && state.roomCode.isNotBlank()) {
            viewModelScope.launch {
                webRoomSyncManager.sendUndo(state.serverBaseUrl, state.roomCode)
            }
        }
        val latest = state.eventLogs.firstOrNull() ?: return
        _uiState.update { cur ->
            val updatedPlayers = cur.players.map { p ->
                var updated = p
                if (p.id == latest.playerId) {
                    updated = when (latest.type) {
                        EventType.GOAL -> updated.copy(goals = (updated.goals - 1).coerceAtLeast(0))
                        EventType.ASSIST -> updated.copy(assists = (updated.assists - 1).coerceAtLeast(0))
                        EventType.MISTAKE -> updated.copy(mistakes = (updated.mistakes - 1).coerceAtLeast(0))
                        EventType.POST -> updated.copy(posts = (updated.posts - 1).coerceAtLeast(0))
                    }
                }
                if (!latest.assistPlayerId.isNullOrBlank() && p.id == latest.assistPlayerId) {
                    updated = updated.copy(assists = (updated.assists - 1).coerceAtLeast(0))
                }
                updated
            }
            cur.copy(
                players = updatedPlayers,
                eventLogs = cur.eventLogs.drop(1)
            )
        }
    }

    fun updatePlayerTelemetry(t: WatchTelemetry) {
        _uiState.update { state ->
            val targetId = if (state.players.any { it.id == t.playerId }) t.playerId else state.watchWearerPlayerId
            val updatedPlayers = state.players.map { p ->
                if (p.id == targetId) {
                    p.copy(
                        distanceMeters = t.distanceMeters,
                        currentHeartRate = t.currentHeartRate,
                        avgHeartRate = t.avgHeartRate,
                        maxHeartRate = t.maxHeartRate,
                        maxSpeedMps = t.maxSpeedMps,
                        isConnectedWatch = true
                    )
                } else p
            }
            state.copy(players = updatedPlayers)
        }
    }

    fun updatePlayerDistance(playerId: String, distanceMeters: Double) {
        _uiState.update { state ->
            val targetPlayerId = if (state.players.any { it.id == playerId }) {
                playerId
            } else {
                state.watchWearerPlayerId
            }
            val updatedPlayers = state.players.map { p ->
                if (p.id == targetPlayerId) p.copy(distanceMeters = distanceMeters) else p
            }
            state.copy(players = updatedPlayers)
        }
    }

    fun updatePlayerGpsRoute(playerId: String, points: List<GpsPoint>) {
        val targetPlayer = _uiState.value.players.find { it.id == playerId }
            ?: _uiState.value.players.find { it.id == _uiState.value.watchWearerPlayerId }
            ?: _uiState.value.players.firstOrNull()
            ?: return
        val route = PlayerRoute(
            playerId = targetPlayer.id,
            playerName = targetPlayer.name,
            points = points,
            totalDistanceMeters = targetPlayer.distanceMeters
        )
        _uiState.update { state ->
            val updatedMap = state.gpsRoutes.toMutableMap()
            updatedMap[targetPlayer.id] = route
            state.copy(gpsRoutes = updatedMap)
        }
    }

    fun simulateGpsMovement() {
        viewModelScope.launch {
            val hostPlayer = _uiState.value.players.find { it.id == _uiState.value.watchWearerPlayerId }
                ?: _uiState.value.players.firstOrNull()
                ?: return@launch
            val baseLat = 37.5665
            val baseLng = 126.9780
            val mockPoints = (0..15).map { i ->
                GpsPoint(
                    latitude = baseLat + (Math.random() - 0.5) * 0.0003,
                    longitude = baseLng + (Math.random() - 0.5) * 0.0004,
                    timestamp = System.currentTimeMillis() + i * 1000,
                    speed = (2.0 + Math.random() * 3.0).toFloat()
                )
            }
            updatePlayerGpsRoute(hostPlayer.id, mockPoints)
            updatePlayerDistance(hostPlayer.id, hostPlayer.distanceMeters + 350.0)
        }
    }

    override fun onCleared() {
        super.onCleared()
        webPollJob?.cancel()
        wearableSyncManager.release()
        nearbySyncManager.stopAll()
        locationTracker.stopTracking()
    }
}
