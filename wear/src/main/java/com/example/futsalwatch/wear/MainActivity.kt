package com.example.futsalwatch.wear

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.*
import com.google.android.gms.wearable.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity(), MessageClient.OnMessageReceivedListener {

    private val json = Json { ignoreUnknownKeys = true }

    private var elapsedTimeSeconds by mutableIntStateOf(0)
    private var gameDurationMinutes by mutableIntStateOf(15)
    private var isTimerRunning by mutableStateOf(false)
    private var matchEndedBanner by mutableStateOf(false)
    private var hasVibratedForEnd by mutableStateOf(false)
    private var lastHandledSyncRequestId by mutableIntStateOf(0)

    private var myPlayerId by mutableStateOf("p_0")
    private var myPlayerName by mutableStateOf("손흥민")
    private var roomCode by mutableStateOf("")

    private var teams by mutableStateOf<List<Team>>(
        listOf(
            Team("team_0", "A팀 (그린)", "#10B981"),
            Team("team_1", "B팀 (블루)", "#3B82F6")
        )
    )
    private var players by mutableStateOf<List<Player>>(
        listOf(
            Player("p_0", "손흥민", "team_0"),
            Player("p_1", "이강인", "team_0"),
            Player("p_2", "김민재", "team_1"),
            Player("p_3", "황희찬", "team_1")
        )
    )

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val locOk = (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        if (locOk && isTimerRunning) {
            MatchTrackingService.start(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Wearable.getMessageClient(this).addListener(this)

        setContent {
            val tracking by MatchTrackingRepository.snapshot.collectAsState()
            WearAppUI(
                elapsedSeconds = elapsedTimeSeconds,
                gameDurationMinutes = gameDurationMinutes,
                isRunning = isTimerRunning,
                matchEndedBanner = matchEndedBanner,
                distanceMeters = tracking.distanceMeters,
                currentHeartRate = tracking.currentHeartRate,
                myPlayerName = myPlayerName,
                roomCode = roomCode,
                teams = teams,
                players = players,
                onToggleTimer = { toggleTimerFromWatch() },
                onSendEvent = { playerId, eventType, assistPlayerId ->
                    when (eventType) {
                        "GOAL" -> vibratePattern(longArrayOf(0, 60, 60, 80))
                        "POST" -> vibratePattern(longArrayOf(0, 120))
                        else -> vibratePattern(longArrayOf(0, 45))
                    }
                    sendEventToPhone(playerId, eventType, assistPlayerId)
                },
                onUndoEvent = {
                    vibratePattern(longArrayOf(0, 45))
                    sendSimpleMessage(MessageType.UNDO_EVENT, "")
                },
                onSyncNow = {
                    vibratePattern(longArrayOf(0, 45))
                    flushTrackingBatchToPhone()
                }
            )
        }
    }

    private fun toggleTimerFromWatch() {
        vibratePattern(longArrayOf(0, 50))
        val nextRunning = !isTimerRunning
        isTimerRunning = nextRunning
        if (nextRunning) {
            matchEndedBanner = false
            hasVibratedForEnd = false
            startTrackingWithPermissionCheck()
        } else {
            // Match paused -> stop service & flush recorded GPS/HR/distance in one batch!
            MatchTrackingService.stop(this)
            flushTrackingBatchToPhone()
        }
        sendSimpleMessage(MessageType.TIMER_TOGGLE, if (nextRunning) "START" else "PAUSE")
    }

    private fun startTrackingWithPermissionCheck() {
        val needed = mutableListOf<String>()
        val fineOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val bodyOk = ContextCompat.checkSelfPermission(this, Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED

        if (!fineOk && !coarseOk) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (!bodyOk) {
            needed.add(Manifest.permission.BODY_SENSORS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifOk = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!notifOk) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (needed.isEmpty()) {
            MatchTrackingService.start(this)
        } else {
            requestPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun vibrateMatchEnded() {
        vibratePattern(longArrayOf(0, 400, 200, 400, 200, 700))
    }

    private fun vibratePattern(timings: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        } catch (e: Exception) {
            Log.e("WearWatch", "Vibration error", e)
        }
    }

    private fun sendSimpleMessage(type: MessageType, payloadText: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val nodes = Wearable.getNodeClient(this@MainActivity).connectedNodes.await()
                val msg = WearableMessage(type = type, payloadJson = payloadText)
                val payload = json.encodeToString(msg).toByteArray(Charsets.UTF_8)
                for (node in nodes) {
                    Wearable.getMessageClient(this@MainActivity).sendMessage(node.id, "/futsal_sync", payload).await()
                }
            } catch (e: Exception) {
                Log.e("WearWatch", "Send error ($type)", e)
            }
        }
    }

    private fun sendEventToPhone(playerId: String, eventType: String, assistPlayerId: String? = null) {
        val payload = if (!assistPlayerId.isNullOrBlank()) "$playerId:$eventType:$assistPlayerId" else "$playerId:$eventType"
        sendSimpleMessage(MessageType.RECORD_EVENT, payload)
    }

    /**
     * Flushes distance, avg/max HR, and GPS route in a single batch (on match end, pause, host request, or manual tap).
     */
    private fun flushTrackingBatchToPhone() {
        val snap = MatchTrackingRepository.snapshot.value
        val telemetry = WatchTelemetry(
            playerId = myPlayerId,
            distanceMeters = snap.distanceMeters,
            currentHeartRate = snap.currentHeartRate,
            avgHeartRate = snap.avgHeartRate,
            maxHeartRate = snap.maxHeartRate,
            maxSpeedMps = snap.maxSpeedMps
        )
        sendSimpleMessage(MessageType.UPDATE_TELEMETRY, json.encodeToString(telemetry))

        val points = MatchTrackingRepository.getPointsSnapshot()
        if (points.isNotEmpty()) {
            val pointsJson = json.encodeToString(points)
            sendSimpleMessage(MessageType.UPDATE_GPS_PATH, "$myPlayerId|$pointsJson")
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        val dataStr = String(event.data, Charsets.UTF_8)
        try {
            val msg = json.decodeFromString<WearableMessage>(dataStr)
            when (msg.type) {
                MessageType.REQUEST_SYNC -> {
                    flushTrackingBatchToPhone()
                }
                MessageType.SYNC_STATE -> {
                    val state = json.decodeFromString<MatchState>(msg.payloadJson)
                    val prevSeconds = elapsedTimeSeconds
                    elapsedTimeSeconds = state.elapsedTimeSeconds
                    gameDurationMinutes = state.settings.gameDurationMinutes
                    roomCode = state.roomCode

                    // Host requested on-demand sync from web/phone
                    if (state.syncRequestId > lastHandledSyncRequestId) {
                        lastHandledSyncRequestId = state.syncRequestId
                        flushTrackingBatchToPhone()
                    }

                    // Match reset
                    if (prevSeconds > 0 && state.elapsedTimeSeconds == 0 && !state.isTimerRunning) {
                        MatchTrackingRepository.reset()
                        hasVibratedForEnd = false
                        matchEndedBanner = false
                    }

                    // Match duration reached -> strong vibration alert, keep tracking in golden-ball extra time!
                    val targetSec = gameDurationMinutes * 60
                    if (targetSec > 0 && elapsedTimeSeconds >= targetSec && !hasVibratedForEnd) {
                        hasVibratedForEnd = true
                        matchEndedBanner = true
                        vibrateMatchEnded()
                    }

                    val wasRunning = isTimerRunning
                    isTimerRunning = state.isTimerRunning
                    if (!wasRunning && isTimerRunning) {
                        startTrackingWithPermissionCheck()
                    } else if (wasRunning && !isTimerRunning) {
                        MatchTrackingService.stop(this)
                        flushTrackingBatchToPhone()
                    }

                    if (state.teams.isNotEmpty()) teams = state.teams
                    if (state.players.isNotEmpty()) {
                        players = state.players
                        val wearer = players.find { it.id == state.watchWearerPlayerId } ?: players.first()
                        myPlayerId = wearer.id
                        myPlayerName = wearer.name
                    }
                }
                else -> {}
            }
        } catch (e: Exception) {
            Log.e("WearWatch", "Error parsing sync state", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Wearable.getMessageClient(this).removeListener(this)
        // Note: Do NOT stop MatchTrackingService in onDestroy so tracking survives screen-off/background!
    }
}

@Composable
fun WearAppUI(
    elapsedSeconds: Int,
    gameDurationMinutes: Int,
    isRunning: Boolean,
    matchEndedBanner: Boolean,
    distanceMeters: Double,
    currentHeartRate: Int,
    myPlayerName: String,
    roomCode: String,
    teams: List<Team>,
    players: List<Player>,
    onToggleTimer: () -> Unit,
    onSendEvent: (String, String, String?) -> Unit,
    onUndoEvent: () -> Unit,
    onSyncNow: () -> Unit
) {
    val min = elapsedSeconds / 60
    val sec = elapsedSeconds % 60
    val timeStr = "%02d:%02d".format(min, sec)
    val distKm = "%.2fkm".format(distanceMeters / 1000.0)

    // 1 = Home & Team Select, 2 = Full-Screen Player Select, 3 = Full-Screen 2x2 G/A/T/P, 4 = Linked Assist Select
    var step by remember { mutableIntStateOf(1) }
    var selectedTeam by remember { mutableStateOf<Team?>(null) }
    var selectedPlayer by remember { mutableStateOf<Player?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(1600L)
            toastMsg = null
        }
    }

    Scaffold {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            when (step) {
                1 -> {
                    // --- STEP 1: HEADER + CONTROLS + TEAM SELECTION ---
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 14.dp, bottom = 10.dp, start = 12.dp, end = 12.dp)
                    ) {
                        Text(
                            text = if (matchEndedBanner) "🔔 종료! $timeStr" else timeStr,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = when {
                                matchEndedBanner -> Color(0xFFF43F5E)
                                isRunning -> Color(0xFF34D399)
                                else -> Color.White
                            }
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("🏃$distKm", fontSize = 9.sp, color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
                            Text(
                                text = if (currentHeartRate > 0) "❤️$currentHeartRate" else "❤️--",
                                fontSize = 9.sp,
                                color = Color(0xFFFB7185),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (roomCode.isNotEmpty()) "#$roomCode" else myPlayerName,
                                fontSize = 8.sp,
                                color = Color(0xFF38BDF8)
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            CompactChip(
                                onClick = onToggleTimer,
                                colors = ChipDefaults.chipColors(
                                    backgroundColor = if (isRunning) Color(0xFFF59E0B) else Color(0xFF10B981)
                                ),
                                label = {
                                    Text(
                                        text = if (isRunning) "⏸ 정지" else "▶ 시작",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.Black
                                    )
                                }
                            )
                            CompactChip(
                                onClick = {
                                    onUndoEvent()
                                    toastMsg = "↩ 취소됨"
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF334155)),
                                label = { Text("↩ 취소", fontSize = 8.sp, color = Color.White) }
                            )
                            CompactChip(
                                onClick = {
                                    onSyncNow()
                                    toastMsg = "📡 전송됨"
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                                label = { Text("🔄", fontSize = 8.sp, color = Color(0xFF38BDF8)) }
                            )
                        }

                        if (toastMsg != null) {
                            Text(toastMsg!!, fontSize = 9.sp, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "팀 선택 (${gameDurationMinutes}분)",
                            fontSize = 9.sp,
                            color = Color(0xFF94A3B8)
                        )

                        ScalingLazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            items(teams.size) { index ->
                                val team = teams[index]
                                val teamColor = try {
                                    Color(android.graphics.Color.parseColor(team.colorHex))
                                } catch (_: Exception) {
                                    Color(0xFF10B981)
                                }
                                Chip(
                                    onClick = {
                                        selectedTeam = team
                                        step = 2
                                    },
                                    colors = ChipDefaults.chipColors(backgroundColor = teamColor),
                                    label = {
                                        Text(
                                            text = team.name,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                2 -> {
                    // --- STEP 2: FULL-SCREEN PLAYER SELECTION (Top header hidden!) ---
                    val currentTeam = selectedTeam
                    val filtered = players.filter { it.teamId == currentTeam?.id }
                    val displayPlayers = if (filtered.isNotEmpty()) filtered else players

                    ScalingLazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item {
                            CompactChip(
                                onClick = {
                                    step = 1
                                    selectedTeam = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF475569)),
                                label = {
                                    Text(
                                        text = "◀ ${currentTeam?.name?.take(4) ?: "팀"} (뒤로)",
                                        fontSize = 10.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            )
                        }
                        items(displayPlayers.size) { index ->
                            val p = displayPlayers[index]
                            Chip(
                                onClick = {
                                    selectedPlayer = p
                                    step = 3
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                                label = {
                                    Text(
                                        text = "${p.name}  G${p.goals} A${p.assists}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            )
                        }
                    }
                }

                3 -> {
                    // --- STEP 3: FULL-SCREEN 2x2 CIRCULAR G / A / T / P ---
                    val p = selectedPlayer
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        CompactChip(
                            onClick = {
                                step = 2
                                selectedPlayer = null
                            },
                            colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF475569)),
                            label = {
                                Text(
                                    text = "◀ ${p?.name ?: "선수"}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Row 1: G (Goal -> goes to Step 4 Assist Picker!) & A (Assist)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircleStatButton(
                                letter = "G",
                                subLabel = "골",
                                bgColor = Color(0xFF10B981)
                            ) {
                                if (p != null) {
                                    step = 4
                                }
                            }
                            CircleStatButton(
                                letter = "A",
                                subLabel = "어시",
                                bgColor = Color(0xFF3B82F6)
                            ) {
                                if (p != null) {
                                    onSendEvent(p.id, "ASSIST", null)
                                    toastMsg = "🅰️ ${p.name} A!"
                                }
                                step = 1
                                selectedTeam = null
                                selectedPlayer = null
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Row 2: T (Turnover/Mistake) & P (Post/골대)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircleStatButton(
                                letter = "T",
                                subLabel = "실수",
                                bgColor = Color(0xFFEF4444)
                            ) {
                                if (p != null) {
                                    onSendEvent(p.id, "MISTAKE", null)
                                    toastMsg = "⚠️ ${p.name} T!"
                                }
                                step = 1
                                selectedTeam = null
                                selectedPlayer = null
                            }
                            CircleStatButton(
                                letter = "P",
                                subLabel = "골대",
                                bgColor = Color(0xFFF59E0B)
                            ) {
                                if (p != null) {
                                    onSendEvent(p.id, "POST", null)
                                    toastMsg = "🥅 ${p.name} P!"
                                }
                                step = 1
                                selectedTeam = null
                                selectedPlayer = null
                            }
                        }
                    }
                }

                4 -> {
                    // --- STEP 4: FULL-SCREEN LINKED ASSIST PICKER FOR GOAL ---
                    val scorer = selectedPlayer
                    val teammates = players.filter { it.teamId == scorer?.teamId && it.id != scorer?.id }

                    ScalingLazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item {
                            CompactChip(
                                onClick = { step = 3 },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF475569)),
                                label = { Text("◀ ${scorer?.name ?: "골"} 어시 누구?", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                            )
                        }
                        item {
                            Chip(
                                onClick = {
                                    if (scorer != null) {
                                        onSendEvent(scorer.id, "GOAL", null)
                                        toastMsg = "⚽ ${scorer.name} 단독골!"
                                    }
                                    step = 1
                                    selectedTeam = null
                                    selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF10B981)),
                                label = { Text("어시 없음 (단독골)", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.Black) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            )
                        }
                        items(teammates.size) { idx ->
                            val mate = teammates[idx]
                            Chip(
                                onClick = {
                                    if (scorer != null) {
                                        onSendEvent(scorer.id, "GOAL", mate.id)
                                        toastMsg = "⚽${scorer.name} (🅰️${mate.name})"
                                    }
                                    step = 1
                                    selectedTeam = null
                                    selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                                label = { Text("🅰️ ${mate.name}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleStatButton(
    letter: String,
    subLabel: String,
    bgColor: Color,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = letter,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                lineHeight = 20.sp
            )
            Text(
                text = subLabel,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.9f),
                lineHeight = 10.sp
            )
        }
    }
}
