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
import com.example.futsalwatch.data.model.EventType
import com.example.futsalwatch.data.model.Player
import com.example.futsalwatch.data.model.Team

@Composable
fun PlayerCard(
    player: Player,
    team: Team?,
    onRecordEvent: (String, EventType) -> Unit,
    modifier: Modifier = Modifier
) {
    val teamColor = try {
        Color(android.graphics.Color.parseColor(team?.colorHex ?: "#9CA3AF"))
    } catch (e: Exception) {
        Color(0xFF9CA3AF)
    }

    val distanceKm = "%.2f km".format(player.distanceMeters / 1000.0)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Team indicator bar
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(48.dp)
                    .background(teamColor, RoundedCornerShape(3.dp))
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = player.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = team?.name ?: "미배정",
                        style = MaterialTheme.typography.labelSmall,
                        color = teamColor
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "⚽ ${player.goals}골",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF34D399)
                    )
                    Text(
                        text = "🅰️ ${player.assists}어시",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF60A5FA)
                    )
                    Text(
                        text = "⚠️ ${player.mistakes}실수",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFF87171)
                    )
                    Text(
                        text = "🏃 $distanceKm",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFBBF24),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Fast record buttons
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.GOAL) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF10B981)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("⚽", fontSize = 14.sp)
                        }
                    }
                }

                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.ASSIST) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF3B82F6)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("🅰️", fontSize = 14.sp)
                        }
                    }
                }

                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.MISTAKE) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFEF4444)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("⚠️", fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}
