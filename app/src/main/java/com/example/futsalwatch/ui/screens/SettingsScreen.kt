package com.example.futsalwatch.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.MatchState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: MatchState,
    onCreateWebRoom: (String, String, Int, Int, Int, Boolean) -> Unit,
    onConnectWebRoom: (String, String) -> Unit,
    onDisconnectWebRoom: () -> Unit,
    onUpdateSettings: (Int, Int, Int, Boolean) -> Unit,
    onAddPlayer: (String) -> Unit,
    onRemovePlayer: (String) -> Unit,
    onProceedToTeamAssignment: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var serverUrl by remember(state.serverBaseUrl) { mutableStateOf(state.serverBaseUrl) }
    var hostNameInput by remember { mutableStateOf("") }
    var roomCodeInput by remember(state.roomCode) { mutableStateOf(state.roomCode) }
    var newPlayerName by remember { mutableStateOf("") }
    var totalPlayers by remember(state.settings.totalPlayers) { mutableIntStateOf(state.settings.totalPlayers) }
    var teamCount by remember(state.settings.teamCount) { mutableIntStateOf(state.settings.teamCount) }
    var gameDurationMinutes by remember(state.settings.gameDurationMinutes) { mutableIntStateOf(state.settings.gameDurationMinutes) }
    var isRandom by remember(state.settings.isRandomAssignment) { mutableStateOf(state.settings.isRandomAssignment) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "⚙️ 풋살 매치 설정",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "총 인원, 팀 수, 경기 시간 및 참가 선수 명단을 설정합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
        }

        // Web Room Bridge Card (Render Server Sync)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🌐 웹 경기 방 연동 (Render 브릿지)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF10B981)
                        )
                        Text(
                            text = if (state.isWebConnected) "🟢 연결됨 (${state.roomCode})" else "⚪ 미연결",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (state.isWebConnected) Color(0xFF34D399) else Color.Gray
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "웹에서 만든 방 코드를 입력하면 갤럭시워치의 뛴 거리·심박·GPS·골/어시가 웹으로 실시간 공유됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Render 서버 주소") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    if (!state.isWebConnected) {
                        OutlinedTextField(
                            value = hostNameInput,
                            onValueChange = { hostNameInput = it },
                            label = { Text("방장 이름 (새 방 만들 때)") },
                            placeholder = { Text("예: 홍길동 (미입력 시 '방장')") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                onCreateWebRoom(
                                    serverUrl,
                                    hostNameInput,
                                    state.players.size.coerceAtLeast(4),
                                    teamCount,
                                    gameDurationMinutes,
                                    isRandom
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                        ) {
                            Text("🚀 앱에서 새 웹 방 바로 만들기", fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    } else {
                        val inviteUrl = "${state.serverBaseUrl.trimEnd('/')}/room/${state.roomCode}"
                        Button(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "⚽ 풋살 경기 방 초대!\n링크로 들어와서 이름만 입력하면 자동 참가됩니다:\n$inviteUrl"
                                    )
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "초대 링크 공유"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share")
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("📤 카톡 초대 링크 공유 (${state.roomCode})", fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = roomCodeInput,
                            onValueChange = { roomCodeInput = it.uppercase().take(6) },
                            label = { Text("또는 기존 방 코드 (4자리)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        if (state.isWebConnected) {
                            Button(
                                onClick = onDisconnectWebRoom,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                            ) {
                                Text("해제")
                            }
                        } else {
                            Button(
                                onClick = { onConnectWebRoom(serverUrl, roomCodeInput) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                            ) {
                                Text("코드 연결")
                            }
                        }
                    }
                    if (!state.webSyncError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "⚠️ ${state.webSyncError}",
                            fontSize = 11.sp,
                            color = Color(0xFFF87171)
                        )
                    }
                }
            }
        }

        // Match Settings Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "1. 경기 기본 조건 설정",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF38BDF8)
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Team Count Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("팀 수 설정", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${teamCount}개 팀", color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = teamCount.toFloat(),
                        onValueChange = { teamCount = it.toInt() },
                        valueRange = 2f..4f,
                        steps = 1
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Duration Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("경기 시간", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${gameDurationMinutes}분", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = gameDurationMinutes.toFloat(),
                        onValueChange = { gameDurationMinutes = it.toInt() },
                        valueRange = 5f..45f,
                        steps = 7
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Team Assignment Mode (Random vs Manual)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("팀 배정 방식", color = Color.White, fontWeight = FontWeight.Bold)
                            Text(
                                if (isRandom) "자동 랜덤 배정" else "사용자 수동 배정",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                        Switch(
                            checked = isRandom,
                            onCheckedChange = {
                                isRandom = it
                                onUpdateSettings(totalPlayers, teamCount, gameDurationMinutes, isRandom)
                            }
                        )
                    }
                }
            }
        }

        // Roster Management Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "2. 선수 명단 관리 (${state.players.size}명)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF38BDF8)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Add player row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newPlayerName,
                            onValueChange = { newPlayerName = it },
                            placeholder = { Text("선수 이름 입력") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                if (newPlayerName.isNotBlank()) {
                                    onAddPlayer(newPlayerName.trim())
                                    newPlayerName = ""
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add")
                            Text("추가")
                        }
                    }
                }
            }
        }

        // Roster list items
        items(state.players) { player ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(player.name, fontWeight = FontWeight.Bold, color = Color.White)
                    IconButton(onClick = { onRemovePlayer(player.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove", tint = Color(0xFFEF4444))
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    onUpdateSettings(totalPlayers, teamCount, gameDurationMinutes, isRandom)
                    onProceedToTeamAssignment()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
            ) {
                Text("다음 단계: 팀 구성 확인 ➡️", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
