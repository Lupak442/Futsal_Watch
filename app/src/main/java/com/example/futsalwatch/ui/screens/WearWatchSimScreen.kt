package com.example.futsalwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.EventType
import com.example.futsalwatch.data.model.MatchState
import com.example.futsalwatch.data.model.Player
import com.example.futsalwatch.data.model.Team

@Composable
fun WearWatchSimScreen(
    state: MatchState,
    onStartTimer: () -> Unit,
    onPauseTimer: () -> Unit,
    onResetTimer: () -> Unit,
    onRecordEvent: (String, EventType) -> Unit,
    onSimulateGps: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Navigation state: 1 = Team Select, 2 = Player Select, 3 = Event Select
    var step by remember { mutableIntStateOf(1) }
    var selectedTeam by remember { mutableStateOf<Team?>(null) }
    var selectedPlayer by remember { mutableStateOf<Player?>(null) }
    var showSimNotice by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "⌚ Wear OS 스마트워치 실물 시뮬레이터",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = "원형 시계 화면 핏: 팀 선택 ➔ 선수 선택 ➔ 골/어시/실수 입력 (뒤로가기 & 거리 전송 현황)",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Circular Smartwatch Body Frame
        Box(
            modifier = Modifier
                .size(310.dp)
                .clip(CircleShape)
                .background(Color(0xFF0F172A))
                .border(6.dp, Color(0xFF334155), CircleShape)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                // Match Timer Header
                val totalSeconds = state.elapsedTimeSeconds
                val min = totalSeconds / 60
                val sec = totalSeconds % 60
                val timeStr = "%02d:%02d".format(min, sec)

                Text(
                    text = "FUTSAL WATCH",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF10B981)
                )

                Text(
                    text = timeStr,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = if (state.isTimerRunning) Color(0xFF34D399) else Color.White
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val hostDist = state.players.firstOrNull()?.distanceMeters ?: 0.0
                    val distKm = "%.2f km".format(hostDist / 1000.0)
                    Text("🏃 $distKm", fontSize = 10.sp, color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
                    Text("• 📡 폰 연동 🟢", fontSize = 8.sp, color = Color(0xFF10B981))
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Timer Controls & Manual Distance Sync
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { if (state.isTimerRunning) onPauseTimer() else onStartTimer() },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Surface(shape = CircleShape, color = Color(0xFF10B981)) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(
                                    imageVector = if (state.isTimerRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Control",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onResetTimer,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Surface(shape = CircleShape, color = Color(0xFF475569)) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }

                if (showSimNotice) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("✅ 폰으로 뛴 거리 수치 & GPS 경로 전송 완료!", fontSize = 8.sp, color = Color(0xFF34D399))
                }

                LaunchedEffect(showSimNotice) {
                    if (showSimNotice) {
                        kotlinx.coroutines.delay(2000L)
                        showSimNotice = false
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // --- 3-Step Navigation Inside Watch Simulator ---
                when (step) {
                    1 -> {
                        // --- STEP 1: TEAM SELECTION ---
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "1. 팀 선택",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981)
                            )
                            OutlinedButton(
                                onClick = {
                                    onSimulateGps()
                                    showSimNotice = true
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Text("🔄 전송", fontSize = 8.sp, color = Color(0xFF38BDF8))
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))

                        val displayTeams = if (state.teams.isNotEmpty()) state.teams else listOf(
                            Team("team_0", "A팀 (그린)", "#10B981"),
                            Team("team_1", "B팀 (블루)", "#3B82F6")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            displayTeams.forEach { team ->
                                val teamColor = try {
                                    Color(android.graphics.Color.parseColor(team.colorHex))
                                } catch (e: Exception) {
                                    Color(0xFF10B981)
                                }
                                Button(
                                    onClick = {
                                        selectedTeam = team
                                        step = 2
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = teamColor),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(team.name, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    2 -> {
                        // --- STEP 2: PLAYER SELECTION ---
                        val currentTeam = selectedTeam
                        Text(
                            text = "${currentTeam?.name ?: "팀"} - 선수 선택",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF38BDF8)
                        )
                        Spacer(modifier = Modifier.height(2.dp))

                        // Compact side-by-side buttons: Back to Team Selection + Sync Button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    step = 1
                                    selectedTeam = null
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Text("◀ 팀 선택", fontSize = 8.sp, color = Color.LightGray)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSimulateGps()
                                    showSimNotice = true
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Text("🔄 전송", fontSize = 8.sp, color = Color(0xFF38BDF8))
                            }
                        }

                        val wearerPlayer = state.players.find { it.id == state.watchWearerPlayerId }
                        val wearerName = wearerPlayer?.name ?: "김철수"
                        Text("⌚ 워치 착용자: $wearerName", fontSize = 8.sp, color = Color(0xFF38BDF8))
                        Spacer(modifier = Modifier.height(2.dp))

                        val filteredPlayers = state.players.filter { it.teamId == currentTeam?.id }
                        val displayPlayers = if (filteredPlayers.isNotEmpty()) filteredPlayers else state.players

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            displayPlayers.chunked(2).forEach { rowPlayers ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowPlayers.forEach { p ->
                                        val isWearer = p.id == state.watchWearerPlayerId
                                        Button(
                                            onClick = {
                                                selectedPlayer = p
                                                step = 3
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isWearer) Color(0xFF0284C7) else Color(0xFF1E293B)
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = if (isWearer) "⌚ ${p.name}" else p.name,
                                                fontSize = 9.sp,
                                                color = Color.White,
                                                fontWeight = if (isWearer) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    }
                                    if (rowPlayers.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        // --- STEP 3: EVENT RECORDING ---
                        val p = selectedPlayer
                        Text(
                            text = "${p?.name ?: "선수"} 기록 선택",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF59E0B)
                        )
                        Spacer(modifier = Modifier.height(2.dp))

                        // Compact side-by-side buttons: Back to Player Selection + Sync Button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    step = 2
                                    selectedPlayer = null
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Text("◀ 선수 선택", fontSize = 8.sp, color = Color.LightGray)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSimulateGps()
                                    showSimNotice = true
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Text("🔄 전송", fontSize = 8.sp, color = Color(0xFF38BDF8))
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        if (p != null) onRecordEvent(p.id, EventType.GOAL)
                                        step = 1; selectedTeam = null; selectedPlayer = null
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Text("G", fontSize = 16.sp, fontWeight = FontWeight.Black)
                                }
                                Button(
                                    onClick = {
                                        if (p != null) onRecordEvent(p.id, EventType.ASSIST)
                                        step = 1; selectedTeam = null; selectedPlayer = null
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6)),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Text("A", fontSize = 16.sp, fontWeight = FontWeight.Black)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        if (p != null) onRecordEvent(p.id, EventType.MISTAKE)
                                        step = 1; selectedTeam = null; selectedPlayer = null
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Text("T", fontSize = 16.sp, fontWeight = FontWeight.Black)
                                }
                                Button(
                                    onClick = {
                                        if (p != null) onRecordEvent(p.id, EventType.POST)
                                        step = 1; selectedTeam = null; selectedPlayer = null
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Text("P", fontSize = 16.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // GPS Simulation trigger
        Button(
            onClick = onSimulateGps,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8B5CF6)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("🛰️ 워치 GPS 뛴 거리 & 이동 경로 전송 시뮬레이션", fontWeight = FontWeight.Bold)
        }
    }
}
