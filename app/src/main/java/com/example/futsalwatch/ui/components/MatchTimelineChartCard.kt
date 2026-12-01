package com.example.futsalwatch.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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

@Composable
fun MatchTimelineChartCard(
    events: List<MatchEvent>,
    durationMinutes: Int,
    modifier: Modifier = Modifier
) {
    var cumulativeMode by remember { mutableStateOf(false) }
    var showPost by remember { mutableStateOf(true) }
    var showGoal by remember { mutableStateOf(true) }
    var showAssist by remember { mutableStateOf(false) }
    var showMistake by remember { mutableStateOf(false) }

    val totalMin = durationMinutes.coerceAtLeast(5)
    val bucketSize = when {
        totalMin <= 10 -> 2
        totalMin <= 20 -> 3
        else -> 5
    }
    val bucketCount = (totalMin + bucketSize - 1) / bucketSize

    val buckets = remember(events, totalMin, cumulativeMode) {
        val raw = List(bucketCount) {
            mutableMapOf(
                EventType.GOAL to 0,
                EventType.ASSIST to 0,
                EventType.MISTAKE to 0,
                EventType.POST to 0
            )
        }
        events.forEach { ev ->
            val min = (ev.timestampSec / 60).toInt()
            val idx = (min / bucketSize).coerceIn(0, bucketCount - 1)
            raw[idx][ev.type] = (raw[idx][ev.type] ?: 0) + 1
        }
        if (cumulativeMode) {
            val running = mutableMapOf(
                EventType.GOAL to 0,
                EventType.ASSIST to 0,
                EventType.MISTAKE to 0,
                EventType.POST to 0
            )
            raw.forEach { map ->
                EventType.entries.forEach { t ->
                    running[t] = (running[t] ?: 0) + (map[t] ?: 0)
                    map[t] = running[t] ?: 0
                }
            }
        }
        raw
    }

    val postCount = events.count { it.type == EventType.POST }

    val activeSeries = buildList {
        if (showPost) add(EventType.POST to Color(0xFFF59E0B))
        if (showGoal) add(EventType.GOAL to Color(0xFF10B981))
        if (showAssist) add(EventType.ASSIST to Color(0xFF38BDF8))
        if (showMistake) add(EventType.MISTAKE to Color(0xFFF43F5E))
    }

    val maxVal = buckets.maxOfOrNull { b ->
        activeSeries.maxOfOrNull { (t, _) -> b[t] ?: 0 } ?: 0
    }?.coerceAtLeast(2) ?: 2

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
                        text = "📈 시간대별 경기 흐름 (골대·득점)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "🥅 총 골대 강타: ${postCount}회",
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
                FilterChip(
                    selected = showPost,
                    onClick = { showPost = !showPost },
                    label = { Text("P 골대", fontSize = 10.sp) }
                )
                FilterChip(
                    selected = showGoal,
                    onClick = { showGoal = !showGoal },
                    label = { Text("G 골", fontSize = 10.sp) }
                )
                FilterChip(
                    selected = showAssist,
                    onClick = { showAssist = !showAssist },
                    label = { Text("A 어시", fontSize = 10.sp) }
                )
                FilterChip(
                    selected = showMistake,
                    onClick = { showMistake = !showMistake },
                    label = { Text("T 실수", fontSize = 10.sp) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .background(Color(0xFF020617), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padX = 12f
                    val padY = 12f
                    val plotW = (w - padX * 2).coerceAtLeast(1f)
                    val plotH = (h - padY * 2).coerceAtLeast(1f)

                    // Grid lines
                    listOf(0f, 0.5f, 1f).forEach { r ->
                        val y = padY + plotH * (1f - r)
                        drawLine(
                            color = Color(0xFF1E293B),
                            start = Offset(padX, y),
                            end = Offset(w - padX, y),
                            strokeWidth = 2f
                        )
                    }

                    activeSeries.forEach { (type, color) ->
                        val path = Path()
                        buckets.forEachIndexed { idx, map ->
                            val value = map[type] ?: 0
                            val x = if (bucketCount <= 1) padX + plotW / 2f else padX + (idx.toFloat() / (bucketCount - 1)) * plotW
                            val y = padY + plotH * (1f - value.toFloat() / maxVal.toFloat())
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            drawCircle(color = color, radius = if (value > 0) 7f else 4f, center = Offset(x, y))
                        }
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(width = 5f, cap = StrokeCap.Round)
                        )
                    }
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
