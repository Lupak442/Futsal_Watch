package com.example.futsalwatch.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.MatchState
import com.example.futsalwatch.data.model.Team

@Composable
fun ScoreboardCard(
    state: MatchState,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "🏆 실시간 팀별 매치 스코어",
                style = MaterialTheme.typography.titleSmall,
                color = Color.Gray,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.teams.forEachIndexed { index, team ->
                    val teamPlayers = state.players.filter { it.teamId == team.id }
                    val totalGoals = teamPlayers.sumOf { it.goals }
                    val totalAssists = teamPlayers.sumOf { it.assists }
                    val totalMistakes = teamPlayers.sumOf { it.mistakes }
                    val parseColor = try {
                        Color(android.graphics.Color.parseColor(team.colorHex))
                    } catch (e: Exception) {
                        Color(0xFF3B82F6)
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = parseColor.copy(alpha = 0.2f),
                            border = androidx.compose.foundation.BorderStroke(2.dp, parseColor)
                        ) {
                            Text(
                                text = team.name,
                                color = parseColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "$totalGoals",
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White
                        )

                        Text(
                            text = "골",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.Gray
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "어시: $totalAssists  |  실수: $totalMistakes",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }

                    if (index < state.teams.size - 1) {
                        Text(
                            text = "VS",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.Gray
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = Color(0xFF334155))
            Spacer(modifier = Modifier.height(12.dp))

            // Connected Smartwatches Status Panel
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⌚ 연동된 스마트워치 기기 현황",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(0xFF38BDF8),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (state.connectedDeviceNames.isNotEmpty()) "${state.connectedDeviceNames.size}대 연동됨 🟢" else "실물 워치 대기 중 🟡",
                    fontSize = 11.sp,
                    color = if (state.connectedDeviceNames.isNotEmpty()) Color(0xFF10B981) else Color(0xFFFBBF24),
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (state.connectedDeviceNames.isEmpty()) {
                Text(
                    text = "현재 연결된 실물 워치가 없습니다. (워치 앱 실행 시 블루투스로 자동 연동되며, 하단 [⌚ 워치 시뮬] 탭에서 가상 워치 테스트 가능)",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.connectedDeviceNames.forEach { name ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1E293B)
                        ) {
                            Text(
                                text = "⌚ $name (실시간 동기화 🟢)",
                                fontSize = 11.sp,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
