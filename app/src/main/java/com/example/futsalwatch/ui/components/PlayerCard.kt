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

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "G ${player.goals}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "A ${player.assists}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF60A5FA),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "T ${player.mistakes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFF87171),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "P ${player.posts}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "🏃$distanceKm",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFBBF24)
                    )
                }
            }

            // Fast record circular G / A / T / P buttons
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.GOAL) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Color(0xFF10B981)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("G", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
                        }
                    }
                }

                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.ASSIST) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Color(0xFF3B82F6)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("A", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
                        }
                    }
                }

                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.MISTAKE) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Color(0xFFEF4444)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("T", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
                        }
                    }
                }

                IconButton(
                    onClick = { onRecordEvent(player.id, EventType.POST) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Color(0xFFF59E0B)) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("P", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
