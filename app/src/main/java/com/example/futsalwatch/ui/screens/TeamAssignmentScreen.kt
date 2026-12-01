package com.example.futsalwatch.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.MatchState

@Composable
fun TeamAssignmentScreen(
    state: MatchState,
    onSetWatchWearer: (String) -> Unit,
    onReshuffleTeams: () -> Unit,
    onAssignPlayerToTeam: (String, String) -> Unit,
    onStartMatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "🎲 팀 배정 및 명단 확인",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "각 팀 구성을 확인하거나 선수 소속 팀을 클릭하여 변경할 수 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "⌚ 스마트워치 착용 선수 (나) 지정",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF38BDF8)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "스마트워치를 차고 뛸 본인(선수)을 선택하세요. 워치에 이름 및 GPS 거리가 연동됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.LightGray
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.players.take(5).forEach { player ->
                            val isWearer = player.id == state.watchWearerPlayerId
                            FilterChip(
                                selected = isWearer,
                                onClick = { onSetWatchWearer(player.id) },
                                label = {
                                    Text(
                                        text = if (isWearer) "⌚ ${player.name}" else player.name,
                                        fontSize = 11.sp,
                                        fontWeight = if (isWearer) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF0284C7),
                                    selectedLabelColor = Color.White,
                                    containerColor = Color(0xFF1E293B),
                                    labelColor = Color.Gray
                                )
                            )
                        }
                    }
                    if (state.players.size > 5) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.players.drop(5).forEach { player ->
                                val isWearer = player.id == state.watchWearerPlayerId
                                FilterChip(
                                    selected = isWearer,
                                    onClick = { onSetWatchWearer(player.id) },
                                    label = {
                                        Text(
                                            text = if (isWearer) "⌚ ${player.name}" else player.name,
                                            fontSize = 11.sp,
                                            fontWeight = if (isWearer) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF0284C7),
                                        selectedLabelColor = Color.White,
                                        containerColor = Color(0xFF1E293B),
                                        labelColor = Color.Gray
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onReshuffleTeams,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8B5CF6)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Casino, contentDescription = "Shuffle")
                Spacer(modifier = Modifier.width(8.dp))
                Text("🎲 팀 랜덤 다시 섞기", fontWeight = FontWeight.Bold)
            }
        }

        // Render each Team
        items(state.teams) { team ->
            val teamPlayers = state.players.filter { it.teamId == team.id }
            val teamColor = try {
                Color(android.graphics.Color.parseColor(team.colorHex))
            } catch (e: Exception) {
                Color(0xFF3B82F6)
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(shape = CircleShape, color = teamColor) {
                            Box(modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = "${team.name} (${teamPlayers.size}명)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    teamPlayers.forEach { player ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(player.name, color = Color.White, fontWeight = FontWeight.SemiBold)

                            // Team selector dropdown/buttons for manual reassignment
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                state.teams.forEach { targetTeam ->
                                    val isSelected = targetTeam.id == player.teamId
                                    val targetColor = try {
                                        Color(android.graphics.Color.parseColor(targetTeam.colorHex))
                                    } catch (e: Exception) {
                                        Color.Gray
                                    }

                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { onAssignPlayerToTeam(player.id, targetTeam.id) },
                                        label = { Text(targetTeam.name.take(2), fontSize = 10.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = targetColor,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onStartMatch,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Start")
                Spacer(modifier = Modifier.width(8.dp))
                Text("풋살 경기 시작! (워치 연동 대기)", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
