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
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {

    private val webClient = DirectWebClient("https://futsal-watch.onrender.com")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pollJob: Job? = null

    private var recentRooms by mutableStateOf<List<RoomSummaryDto>>(emptyList())
    private var isLoadingRooms by mutableStateOf(false)
    private var roomLoadError by mutableStateOf<String?>(null)

    private var activeRoomCode by mutableStateOf<String?>(null)
    private var elapsedTimeSeconds by mutableIntStateOf(0)
    private var gameDurationMinutes by mutableIntStateOf(15)
    private var currentQuarter by mutableIntStateOf(1)
    private var isTimerRunning by mutableStateOf(false)
    private var matchEndedBanner by mutableStateOf(false)
    private var hasVibratedForEnd by mutableStateOf(false)
    private var lastHandledSyncRequestId by mutableIntStateOf(0)

    private var myPlayerId by mutableStateOf("p_0")
    private var myPlayerName by mutableStateOf("방장")

    private var teams by mutableStateOf<List<Team>>(emptyList())
    private var players by mutableStateOf<List<Player>>(emptyList())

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
        refreshRecentRooms()

        setContent {
            val tracking by MatchTrackingRepository.snapshot.collectAsState()
            WearStandaloneAppUI(
                recentRooms = recentRooms,
                isLoadingRooms = isLoadingRooms,
                roomLoadError = roomLoadError,
                activeRoomCode = activeRoomCode,
                elapsedSeconds = elapsedTimeSeconds,
                gameDurationMinutes = gameDurationMinutes,
                currentQuarter = currentQuarter,
                isRunning = isTimerRunning,
                matchEndedBanner = matchEndedBanner,
                distanceMeters = tracking.distanceMeters,
                currentHeartRate = tracking.currentHeartRate,
                myPlayerName = myPlayerName,
                teams = teams,
                players = players,
                onRefreshRooms = { refreshRecentRooms() },
                onSelectRoom = { code -> connectToRoom(code) },
                onLeaveRoom = { disconnectRoom() },
                onToggleTimer = { toggleTimerFromWatch() },
                onSendEvent = { playerId, eventType, assistPlayerId ->
                    when (eventType) {
                        "GOAL" -> vibratePattern(longArrayOf(0, 60, 60, 80))
                        "POST" -> vibratePattern(longArrayOf(0, 120))
                        else -> vibratePattern(longArrayOf(0, 45))
                    }
                    activeRoomCode?.let { code ->
                        scope.launch { webClient.sendEvent(code, playerId, eventType, assistPlayerId) }
                    }
                },
                onUndoEvent = {
                    vibratePattern(longArrayOf(0, 45))
                    activeRoomCode?.let { code ->
                        scope.launch { webClient.sendUndo(code) }
                    }
                },
                onSyncNow = {
                    vibratePattern(longArrayOf(0, 45))
                    flushTrackingBatchToWeb()
                }
            )
        }
    }

    private fun refreshRecentRooms() {
        isLoadingRooms = true
        roomLoadError = null
        scope.launch {
            val res = webClient.fetchRecentRooms()
            res.onSuccess { list ->
                recentRooms = list
                isLoadingRooms = false
            }.onFailure { err ->
                roomLoadError = "서버 깨우는 중... 다시 눌러주세요 (${err.message})"
                isLoadingRooms = false
            }
        }
    }

    private fun connectToRoom(code: String) {
        vibratePattern(longArrayOf(0, 50))
        activeRoomCode = code.uppercase()
        lastHandledSyncRequestId = 0
        hasVibratedForEnd = false
        matchEndedBanner = false

        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive && activeRoomCode != null) {
                val res = webClient.fetchRoom(activeRoomCode!!)
                res.onSuccess { remote ->
                    applyRemoteRoom(remote)
                }
                delay(2500L)
            }
        }
    }

    private fun disconnectRoom() {
        pollJob?.cancel()
        pollJob = null
        activeRoomCode = null
        refreshRecentRooms()
    }

    private fun applyRemoteRoom(remote: RemoteRoomDto) {
        val prevSeconds = elapsedTimeSeconds
        elapsedTimeSeconds = remote.elapsedTimeSeconds
        gameDurationMinutes = remote.settings.gameDurationMinutes
        currentQuarter = remote.settings.currentQuarter

        // Quarter/match reset
        if (prevSeconds > 0 && remote.elapsedTimeSeconds == 0 && !remote.isTimerRunning) {
            hasVibratedForEnd = false
            matchEndedBanner = false
        }

        // Host requested on-demand sync OR quarter/match finished -> batch flush GPS & HR!
        if (remote.syncRequestId > lastHandledSyncRequestId) {
            lastHandledSyncRequestId = remote.syncRequestId
            flushTrackingBatchToWeb()
        }

        // Golden-ball extra time notification (keep tracking!)
        val targetSec = gameDurationMinutes * 60
        if (targetSec > 0 && elapsedTimeSeconds >= targetSec && !hasVibratedForEnd) {
            hasVibratedForEnd = true
            matchEndedBanner = true
            vibratePattern(longArrayOf(0, 400, 200, 400, 200, 700))
        }

        val wasRunning = isTimerRunning
        isTimerRunning = remote.isTimerRunning
        if (!wasRunning && isTimerRunning) {
            startTrackingWithPermissionCheck()
        } else if (wasRunning && !isTimerRunning) {
            MatchTrackingService.stop(this)
            flushTrackingBatchToWeb()
        }

        if (remote.teams.isNotEmpty()) teams = remote.teams
        if (remote.players.isNotEmpty()) {
            players = remote.players
            val host = players.first()
            myPlayerId = host.id
            myPlayerName = host.name
        }
    }

    private fun toggleTimerFromWatch() {
        val code = activeRoomCode ?: return
        vibratePattern(longArrayOf(0, 50))
        val nextRunning = !isTimerRunning
        isTimerRunning = nextRunning
        if (nextRunning) {
            matchEndedBanner = false
            hasVibratedForEnd = false
            startTrackingWithPermissionCheck()
        } else {
            MatchTrackingService.stop(this)
            flushTrackingBatchToWeb()
        }
        scope.launch {
            webClient.sendTimer(code, if (nextRunning) "START" else "PAUSE")
        }
    }

    private fun flushTrackingBatchToWeb() {
        val code = activeRoomCode ?: return
        val snap = MatchTrackingRepository.snapshot.value
        val pts = MatchTrackingRepository.getPointsSnapshot()
        scope.launch {
            webClient.sendTelemetry(code, myPlayerId, snap, pts)
        }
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
        if (!bodyOk) needed.add(Manifest.permission.BODY_SENSORS)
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

    override fun onDestroy() {
        super.onDestroy()
        pollJob?.cancel()
        scope.cancel()
        // MatchTrackingService stays alive in foreground if match is running!
    }
}

@Composable
fun WearStandaloneAppUI(
    recentRooms: List<RoomSummaryDto>,
    isLoadingRooms: Boolean,
    roomLoadError: String?,
    activeRoomCode: String?,
    elapsedSeconds: Int,
    gameDurationMinutes: Int,
    currentQuarter: Int,
    isRunning: Boolean,
    matchEndedBanner: Boolean,
    distanceMeters: Double,
    currentHeartRate: Int,
    myPlayerName: String,
    teams: List<Team>,
    players: List<Player>,
    onRefreshRooms: () -> Unit,
    onSelectRoom: (String) -> Unit,
    onLeaveRoom: () -> Unit,
    onToggleTimer: () -> Unit,
    onSendEvent: (String, String, String?) -> Unit,
    onUndoEvent: () -> Unit,
    onSyncNow: () -> Unit
) {
    // STEP 0: No room selected yet -> 1-Tap Recent Room Picker!
    if (activeRoomCode == null) {
        Scaffold {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                ScalingLazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item {
                        Text(
                            text = "⚽ 경기 방 선택",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF10B981)
                        )
                    }
                    item {
                        CompactChip(
                            onClick = onRefreshRooms,
                            colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                            label = {
                                Text(
                                    text = if (isLoadingRooms) "불러오는 중..." else "🔄 방 목록 새로고침",
                                    fontSize = 9.sp,
                                    color = Color(0xFF38BDF8),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                    }
                    if (!roomLoadError.isNullOrBlank()) {
                        item {
                            Text(
                                text = roomLoadError,
                                fontSize = 9.sp,
                                color = Color(0xFFF59E0B)
                            )
                        }
                    } else if (!isLoadingRooms && recentRooms.isEmpty()) {
                        item {
                            Text(
                                text = "웹에서 방을 먼저 만들어주세요!",
                                fontSize = 10.sp,
                                color = Color.Gray
                            )
                        }
                    }
                    items(recentRooms.size) { idx ->
                        val r = recentRooms[idx]
                        Chip(
                            onClick = { onSelectRoom(r.code) },
                            colors = ChipDefaults.chipColors(
                                backgroundColor = if (r.isMatchFinished) Color(0xFF334155) else Color(0xFF065F46)
                            ),
                            label = {
                                Text(
                                    text = "#${r.code} · ${r.hostName} (${r.playerCount}명)",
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
        return
    }

    // CONNECTED TO ROOM -> Steps 1..4
    val min = elapsedSeconds / 60
    val sec = elapsedSeconds % 60
    val timeStr = "%02d:%02d".format(min, sec)
    val distKm = "%.2fkm".format(distanceMeters / 1000.0)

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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 12.dp, bottom = 10.dp, start = 12.dp, end = 12.dp)
                    ) {
                        Text(
                            text = if (matchEndedBanner) "🔥 $timeStr" else "${currentQuarter}Q $timeStr",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = when {
                                matchEndedBanner -> Color(0xFFF59E0B)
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
                            Text("#$activeRoomCode", fontSize = 8.sp, color = Color(0xFF38BDF8))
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
                                        text = if (isRunning) "⏸" else "▶ 시작",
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
                                label = { Text("↩", fontSize = 8.sp, color = Color.White) }
                            )
                            CompactChip(
                                onClick = {
                                    onSyncNow()
                                    toastMsg = "📡 웹 전송!"
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                                label = { Text("🔄", fontSize = 8.sp, color = Color(0xFF38BDF8)) }
                            )
                            CompactChip(
                                onClick = onLeaveRoom,
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                                label = { Text("방", fontSize = 8.sp, color = Color.LightGray) }
                            )
                        }

                        if (toastMsg != null) {
                            Text(toastMsg!!, fontSize = 9.sp, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(2.dp))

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

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircleStatButton(letter = "G", subLabel = "골", bgColor = Color(0xFF10B981)) {
                                if (p != null) step = 4
                            }
                            CircleStatButton(letter = "A", subLabel = "어시", bgColor = Color(0xFF3B82F6)) {
                                if (p != null) {
                                    onSendEvent(p.id, "ASSIST", null)
                                    toastMsg = "🅰️ ${p.name} A!"
                                }
                                step = 1; selectedTeam = null; selectedPlayer = null
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircleStatButton(letter = "T", subLabel = "실수", bgColor = Color(0xFFEF4444)) {
                                if (p != null) {
                                    onSendEvent(p.id, "MISTAKE", null)
                                    toastMsg = "⚠️ ${p.name} T!"
                                }
                                step = 1; selectedTeam = null; selectedPlayer = null
                            }
                            CircleStatButton(letter = "P", subLabel = "골대", bgColor = Color(0xFFF59E0B)) {
                                if (p != null) {
                                    onSendEvent(p.id, "POST", null)
                                    toastMsg = "🥅 ${p.name} P!"
                                }
                                step = 1; selectedTeam = null; selectedPlayer = null
                            }
                        }
                    }
                }

                4 -> {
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
                                label = {
                                    Text(
                                        text = "◀ ${scorer?.name ?: "골"} 어시 누구?",
                                        fontSize = 9.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            )
                        }
                        item {
                            Chip(
                                onClick = {
                                    if (scorer != null) {
                                        onSendEvent(scorer.id, "GOAL", null)
                                        toastMsg = "⚽ ${scorer.name} 단독골!"
                                    }
                                    step = 1; selectedTeam = null; selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF10B981)),
                                label = {
                                    Text(
                                        text = "어시 없음 (단독골)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.Black
                                    )
                                },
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
                                    step = 1; selectedTeam = null; selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                                label = {
                                    Text(
                                        text = "🅰️ ${mate.name}",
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
