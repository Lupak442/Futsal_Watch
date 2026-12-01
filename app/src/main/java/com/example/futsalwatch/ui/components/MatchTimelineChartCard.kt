package com.example.futsalwatch.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.EventType
import com.example.futsalwatch.data.model.MatchEvent

private val PLAYER_PALETTE = listOf(
    Color(0xFFF59E0B), // Amber
    Color(0xFF10B981), // Emerald
    Color(0xFF38BDF8), // Sky
    Color(0xFFF43F5E), // Rose
    Color(0xFFA855F7), // Purple
    Color(0xFFFB923C), // Orange
    Color(0xFF2DD4BF), // Teal
    Color(0xFFE879F9)  // Fuchsia
)

private data class PlayerLineSeries(
    val id: String,
    val name: String,
    val values: List<Int>,
    val total: Int,
    val color: Color
)

@Composable
fun MatchTimelineChartCard(
    events: List<MatchEvent>,
    durationMinutes: Int,
    modifier: Modifier = Modifier
) {
    var selectedStat by remember { mutableStateOf(EventType.POST) }
    var cumulativeMode by remember { mutableStateOf(true) }

    val totalMin = durationMinutes.coerceAtLeast(5)
    val bucketSize = when {
        totalMin <= 10 -> 2
        totalMin <= 20 -> 3
        else -> 5
    }
    val bucketCount = (totalMin + bucketSize - 1) / bucketSize

    val seriesList = remember(events, totalMin, selectedStat, cumulativeMode) {
        val map = linkedMapOf<String, Pair<String, IntArray>>()
        fun addHit(pId: String, pName: String, tsSec: Long) {
            val min = (tsSec / 60).toInt()
            val idx = (min / bucketSize).coerceIn(0, bucketCount - 1)
            val entry = map.getOrPut(pId) { pName to IntArray(bucketCount) }
            entry.second[idx] += 1
        }
        events.forEach { ev ->
            if (selectedStat == EventType.ASSIST) {
                if (ev.type == EventType.ASSIST) addHit(ev.playerId, ev.playerName, ev.timestampSec)
                else if (ev.type == EventType.GOAL && !ev.assistPlayerId.isNullOrBlank() && !ev.assistPlayerName.isNullOrBlank()) {
                    addHit(ev.assistPlayerId, ev.assistPlayerName, ev.timestampSec)
                }
            } else if (ev.type == selectedStat) {
                addHit(ev.playerId, ev.playerName, ev.timestampSec)
            }
        }
        map.entries
            .sortedByDescending { it.value.second.sum() }
            .mapIndexed { idx, (pId, pair) ->
                val raw = pair.second.toList()
                val values = if (cumulativeMode) {
                    var acc = 0
                    raw.map { v -> acc += v; acc }
                } else raw
                PlayerLineSeries(
                    id = pId,
                    name = pair.first,
                    values = values,
                    total = raw.sum(),
                    color = PLAYER_PALETTE[idx % PLAYER_PALETTE.size]
                )
            }
    }

    val maxVal = seriesList.maxOfOrNull { s -> s.values.maxOrNull() ?: 0 }?.coerceAtLeast(2) ?: 2
    val totalCount = seriesList.sumOf { it.total }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "📈 선수별 시간대 꺾은선 그래프",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "총 ${totalCount}회 · 선수별 색상 비교",
                        fontSize = 11.sp,
                        color = Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = { cumulativeMode = !cumulativeMode }) {
                    Text(
                        text = if (cumulativeMode) "모드: 누적" else "모드: 구간별",
                        fontSize = 11.sp,
                        color = Color(0xFFF59E0B),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    EventType.POST to "P 골대",
                    EventType.GOAL to "G 골",
                    EventType.ASSIST to "A 어시",
                    EventType.MISTAKE to "T 실수"
                ).forEach { (type, label) ->
                    FilterChip(
                        selected = selectedStat == type,
                        onClick = { selectedStat = type },
                        label = { Text(label, fontSize = 10.sp) }
                    )
                }
            }

            // Player color legend
            if (seriesList.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    seriesList.take(4).forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(s.color, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("${s.name}(${s.total})", fontSize = 10.sp, color = Color.LightGray, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .background(Color(0xFF020617), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padX = 12f
                    val padY = 12f
                    val plotW = (w - padX * 2).coerceAtLeast(1f)
                    val plotH = (h - padY * 2).coerceAtLeast(1f)

                    listOf(0f, 0.5f, 1f).forEach { r ->
                        val y = padY + plotH * (1f - r)
                        drawLine(
                            color = Color(0xFF1E293B),
                            start = Offset(padX, y),
                            end = Offset(w - padX, y),
                            strokeWidth = 2f
                        )
                    }

                    seriesList.forEachIndexed { sIdx, s ->
                        val jitter = ((sIdx % 3) - 1) * 3f
                        val path = Path()
                        s.values.forEachIndexed { idx, value ->
                            val x = if (bucketCount <= 1) padX + plotW / 2f else padX + (idx.toFloat() / (bucketCount - 1)) * plotW
                            val y = padY + plotH * (1f - value.toFloat() / maxVal.toFloat()) + jitter
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            drawCircle(color = s.color, radius = if (value > 0) 7f else 3.5f, center = Offset(x, y))
                        }
                        drawPath(
                            path = path,
                            color = s.color,
                            style = Stroke(width = 5f, cap = StrokeCap.Round)
                        )
                    }
                }

                if (seriesList.isEmpty()) {
                    Text("아직 기록이 없습니다.", fontSize = 11.sp, color = Color.Gray)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                for (i in 0 until bucketCount) {
                    val startMin = i * bucketSize
                    val endMin = ((i + 1) * bucketSize).coerceAtMost(totalMin)
                    Text("${startMin}-${endMin}분", fontSize = 9.sp, color = Color.Gray)
                }
            }
        }
    }
}
