package com.example.futsalwatch.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.Player

@Composable
fun LeaderboardCard(
    players: List<Player>,
    modifier: Modifier = Modifier
) {
    val sortedByDistance = players.sortedByDescending { it.distanceMeters }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "🏃 뛴 거리 집계 리더보드 (오프라인 P2P 수신 데이터)",
                style = MaterialTheme.typography.titleSmall,
                color = Color(0xFFFBBF24),
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))

            sortedByDistance.take(5).forEachIndexed { rank, player ->
                val medal = when (rank) {
                    0 -> "🥇 1위"
                    1 -> "🥈 2위"
                    2 -> "🥉 3위"
                    else -> "${rank + 1}위"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = medal,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.width(60.dp)
                        )
                        Text(
                            text = player.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    }

                    val distanceText = if (player.distanceMeters >= 1000) {
                        "%.2f km".format(player.distanceMeters / 1000.0)
                    } else {
                        "%.0f m".format(player.distanceMeters)
                    }

                    Text(
                        text = distanceText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF10B981)
                    )
                }
                if (rank < 4 && rank < sortedByDistance.size - 1) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f), modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}
