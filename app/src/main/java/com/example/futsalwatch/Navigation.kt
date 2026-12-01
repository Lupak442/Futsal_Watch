package com.example.futsalwatch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.futsalwatch.ui.MatchViewModel
import com.example.futsalwatch.ui.screens.LiveMatchScreen
import com.example.futsalwatch.ui.screens.SettingsScreen
import com.example.futsalwatch.ui.screens.TeamAssignmentScreen

enum class ScreenRoute {
    SETTINGS,
    TEAM_ASSIGNMENT,
    LIVE_MATCH
}

@Composable
fun MainNavigation() {
    val viewModel: MatchViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsState()

    var currentScreen by remember { mutableStateOf(ScreenRoute.SETTINGS) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16)),
        color = Color(0xFF090D16)
    ) {
        when (currentScreen) {
            ScreenRoute.SETTINGS -> {
                SettingsScreen(
                    state = uiState,
                    onCreateWebRoom = { url, hostName, total, teams, duration, isRandom ->
                        viewModel.createAndConnectWebRoom(url, hostName, total, teams, duration, isRandom)
                    },
                    onConnectWebRoom = { url, code -> viewModel.connectWebRoom(url, code) },
                    onDisconnectWebRoom = { viewModel.disconnectWebRoom() },
                    onUpdateSettings = { total, teams, duration, isRandom ->
                        viewModel.updateSettings(total, teams, duration, isRandom)
                    },
                    onAddPlayer = { name -> viewModel.addPlayer(name) },
                    onRemovePlayer = { id -> viewModel.removePlayer(id) },
                    onProceedToTeamAssignment = { currentScreen = ScreenRoute.TEAM_ASSIGNMENT },
                    modifier = Modifier.safeDrawingPadding()
                )
            }
            ScreenRoute.TEAM_ASSIGNMENT -> {
                TeamAssignmentScreen(
                    state = uiState,
                    onSetWatchWearer = { playerId -> viewModel.setWatchWearerPlayer(playerId) },
                    onReshuffleTeams = { viewModel.generateTeams() },
                    onAssignPlayerToTeam = { playerId, targetTeamId ->
                        viewModel.manualAssignPlayerToTeam(playerId, targetTeamId)
                    },
                    onStartMatch = { currentScreen = ScreenRoute.LIVE_MATCH },
                    modifier = Modifier.safeDrawingPadding()
                )
            }
            ScreenRoute.LIVE_MATCH -> {
                LiveMatchScreen(
                    state = uiState,
                    onStartTimer = { viewModel.startMatchTimer() },
                    onPauseTimer = { viewModel.pauseMatchTimer() },
                    onResetTimer = { viewModel.resetMatchTimer() },
                    onRequestWatchSync = { viewModel.requestWatchSyncNow() },
                    onRecordEvent = { playerId, eventType, assistPlayerId ->
                        viewModel.recordEvent(playerId, eventType, assistPlayerId)
                    },
                    onSimulateGps = { viewModel.simulateGpsMovement() },
                    onBackToSettings = { currentScreen = ScreenRoute.SETTINGS },
                    modifier = Modifier.safeDrawingPadding()
                )
            }
        }
    }
}
