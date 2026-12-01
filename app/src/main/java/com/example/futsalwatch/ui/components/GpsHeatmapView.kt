package com.example.futsalwatch.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.futsalwatch.data.model.GpsPoint
import com.example.futsalwatch.data.model.PlayerRoute

@Composable
fun GpsHeatmapView(
    routes: Map<String, PlayerRoute>,
    modifier: Modifier = Modifier
) {
    val allPoints = routes.values.flatMap { it.points }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0F291E)) // Dark turf green background
            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "🗺️ 워치 GPS 이동 경로 & 활동 영역 (히트맵)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "GPS 좌표 포인트 ${allPoints.size}개",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF10B981)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2D Futsal Court Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1E4631)) // Field Turf color
                .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height

                // Pitch Line Color
                val linePaint = Color.White.copy(alpha = 0.85f)
                val lineStroke = Stroke(width = 4f)

                // 1. Draw Field Boundary Margin
                val margin = 16f
                val pitchW = width - (margin * 2)
                val pitchH = height - (margin * 2)

                drawRect(
                    color = linePaint,
                    topLeft = Offset(margin, margin),
                    size = Size(pitchW, pitchH),
                    style = lineStroke
                )

                // 2. Draw Halfway Line
                val midX = width / 2f
                drawLine(
                    color = linePaint,
                    start = Offset(midX, margin),
                    end = Offset(midX, height - margin),
                    strokeWidth = 4f
                )

                // 3. Draw Center Circle
                drawCircle(
                    color = linePaint,
                    radius = pitchH * 0.18f,
                    center = Offset(midX, height / 2f),
                    style = lineStroke
                )
                drawCircle(
                    color = linePaint,
                    radius = 6f,
                    center = Offset(midX, height / 2f)
                )

                // 4. Penalty Areas (Left & Right)
                val penRadius = pitchH * 0.35f
                // Left Penalty Arc/Box
                drawRect(
                    color = linePaint,
                    topLeft = Offset(margin, height / 2f - penRadius / 2),
                    size = Size(pitchW * 0.18f, penRadius),
                    style = lineStroke
                )
                // Right Penalty Arc/Box
                drawRect(
                    color = linePaint,
                    topLeft = Offset(width - margin - (pitchW * 0.18f), height / 2f - penRadius / 2),
                    size = Size(pitchW * 0.18f, penRadius),
                    style = lineStroke
                )

                // 5. Draw GPS Movement Polylines & Heat Points
                if (allPoints.isNotEmpty()) {
                    val minLat = allPoints.minOf { it.latitude }
                    val maxLat = allPoints.maxOf { it.latitude }
                    val minLng = allPoints.minOf { it.longitude }
                    val maxLng = allPoints.maxOf { it.longitude }

                    val latRange = (maxLat - minLat).coerceAtLeast(0.00001)
                    val lngRange = (maxLng - minLng).coerceAtLeast(0.00001)

                    routes.values.forEachIndexed { routeIndex, route ->
                        val routeColor = when (routeIndex % 4) {
                            0 -> Color(0xFF38BDF8) // Cyan / Blue
                            1 -> Color(0xFFFACC15) // Gold / Yellow
                            2 -> Color(0xFFF43F5E) // Red / Pink
                            else -> Color(0xFFA855F7) // Purple
                        }

                        val pts = route.points
                        if (pts.isNotEmpty()) {
                            val path = Path()
                            pts.forEachIndexed { index, pt ->
                                // Map Lat/Lng to Pitch Canvas Coordinates
                                val normX = ((pt.longitude - minLng) / lngRange).toFloat()
                                val normY = ((pt.latitude - minLat) / latRange).toFloat()

                                val canvasX = margin + (normX * pitchW)
                                val canvasY = margin + ((1f - normY) * pitchH) // Invert Y for screen

                                if (index == 0) {
                                    path.moveTo(canvasX, canvasY)
                                } else {
                                    path.lineTo(canvasX, canvasY)
                                }

                                // Draw Activity Heat Node Circles
                                drawCircle(
                                    color = routeColor.copy(alpha = 0.4f),
                                    radius = 12f,
                                    center = Offset(canvasX, canvasY)
                                )
                            }

                            if (pts.size >= 2) {
                                drawPath(
                                    path = path,
                                    color = routeColor,
                                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (allPoints.isEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "💡 워치 스톱워치를 시작하면 GPS 이동 경로 및 히트맵이 실시간 드로잉됩니다.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f)
            )
        }
    }
}
