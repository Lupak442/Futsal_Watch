package com.example.futsalwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.EventType
import com.example.futsalwatch.data.model.MatchState
import com.example.futsalwatch.data.model.Player
import com.example.futsalwatch.ui.components.*

@Composable
fun LiveMatchScreen(
    state: MatchState,
    onStartTimer: () -> Unit,
    onPauseTimer: () -> Unit,
    onResetTimer: () -> Unit,
    onRequestWatchSync: () -> Unit,
    onRecordEvent: (String, EventType, String?) -> Unit,
    onSimulateGps: () -> Unit,
    onBackToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingGoalScorer by remember { mutableStateOf<Player?>(null) }

    // Linked Assist Picker Dialog when tapping G (Goal) on Phone
    pendingGoalScorer?.let { scorer ->
        val teammates = state.players.filter { it.teamId == scorer.teamId && it.id != scorer.id }
        AlertDialog(
            onDismissRequest = { pendingGoalScorer = null },
            containerColor = Color(0xFF0F172A),
            title = {
                Text(
                    text = "⚽ ${scorer.name} 골! 어시스트 누구?",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onRecordEvent(scorer.id, EventType.GOAL, null)
                            pendingGoalScorer = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                    ) {
                        Text("어시스트 없음 (단독골 확정!)", fontWeight = FontWeight.Bold)
                    }
                    if (teammates.isNotEmpty()) {
                        Text("같은 팀 어시스트 선택:", fontSize = 12.sp, color = Color.Gray)
                        teammates.chunked(2).forEach { rowMates ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowMates.forEach { mate ->
                                    Button(
                                        onClick = {
                                            onRecordEvent(scorer.id, EventType.GOAL, mate.id)
                                            pendingGoalScorer = null
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B))
                                    ) {
                                        Text("🅰️ ${mate.name}", fontSize = 12.sp, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingGoalScorer = null }) {
                    Text("취소", color = Color.Gray)
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Timer Header
        item {
            MatchTimerHeader(
                state = state,
                onStart = onStartTimer,
                onPause = onPauseTimer,
                onReset = onResetTimer
            )
        }

        // 2. Scoreboard + On-demand Watch Sync Button
        item {
            ScoreboardCard(state = state)
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onRequestWatchSync,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
            ) {
                Text("📡 연결된 워치에서 뛴 거리·심박·히트맵 지금 가져오기", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        // 3. Tab Navigation Bar
        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF1E293B),
                contentColor = Color.White
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("⚽ 선수 기록", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("🏃 뛴 거리", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("🗺️ GPS 맵", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    text = { Text("⌚ 워치 시뮬", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
            }
        }

        // Tab Contents
        when (selectedTab) {
            0 -> {
                // Player List with Fast Stat Entry Buttons
                items(state.players) { player ->
                    val team = state.teams.find { it.id == player.teamId }
                    PlayerCard(
                        player = player,
                        team = team,
                        onRecordEvent = { pId, evType ->
                            if (evType == EventType.GOAL) {
                                pendingGoalScorer = player
                            } else {
                                onRecordEvent(pId, evType, null)
                            }
                        }
                    )
                }
            }
            1 -> {
                // Distance Leaderboard
                item {
                    LeaderboardCard(players = state.players)
                }
            }
            2 -> {
                // GPS Pitch Polyline & Heatmap Canvas View
                item {
                    GpsHeatmapView(routes = state.gpsRoutes)
                }
            }
            3 -> {
                // Watch Simulator Panel
                item {
                    WearWatchSimScreen(
                        state = state,
                        onStartTimer = onStartTimer,
                        onPauseTimer = onPauseTimer,
                        onResetTimer = onResetTimer,
                        onRecordEvent = { pId, evType ->
                            if (evType == EventType.GOAL) {
                                pendingGoalScorer = state.players.find { it.id == pId }
                            } else {
                                onRecordEvent(pId, evType, null)
                            }
                        },
                        onSimulateGps = onSimulateGps
                    )
                }
            }
        }

        // 4. Real-time Match Feed Log
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "📜 타임라인 피드",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.Gray,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    if (state.eventLogs.isEmpty()) {
                        Text(
                            text = "아직 기록된 이벤트가 없습니다. 워치나 폰에서 골/어시/실수를 눌러보세요!",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    } else {
                        state.eventLogs.take(8).forEach { event ->
                            val min = event.timestampSec / 60
                            val sec = event.timestampSec % 60
                            val timeStr = "%02d:%02d".format(min, sec)

                            val iconStr = when (event.type) {
                                EventType.GOAL -> if (!event.assistPlayerName.isNullOrBlank()) {
                                    "⚽ 골 (🅰️ ${event.assistPlayerName})"
                                } else "⚽ 단독골"
                                EventType.ASSIST -> "🅰️ 어시 (A)"
                                EventType.MISTAKE -> "⚠️ 실수 (T)"
                                EventType.POST -> "🥅 골대 (P)"
                            }
                            val eventColor = when (event.type) {
                                EventType.GOAL -> Color(0xFF34D399)
                                EventType.ASSIST -> Color(0xFF60A5FA)
                                EventType.MISTAKE -> Color(0xFFF87171)
                                EventType.POST -> Color(0xFFF59E0B)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(timeStr, color = Color.Gray, fontSize = 12.sp)
                                Text("${event.playerName} - $iconStr", color = eventColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 5. Time-bucketed Line Chart (Posts / Goals / Assists / Mistakes)
        item {
            MatchTimelineChartCard(
                events = state.eventLogs,
                durationMinutes = state.settings.gameDurationMinutes
            )
        }

        item {
            OutlinedButton(
                onClick = onBackToSettings,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Text("⚙️ 매치 설정으로 돌아가기")
            }
        }
    }
}
