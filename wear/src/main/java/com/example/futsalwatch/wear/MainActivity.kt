package com.example.futsalwatch.wear

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.*
import com.google.android.gms.location.*
import com.google.android.gms.wearable.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity(),
    MessageClient.OnMessageReceivedListener,
    SensorEventListener {

    private val json = Json { ignoreUnknownKeys = true }

    private var elapsedTimeSeconds by mutableIntStateOf(0)
    private var gameDurationMinutes by mutableIntStateOf(15)
    private var isTimerRunning by mutableStateOf(false)
    private var matchEndedBanner by mutableStateOf(false)
    private var hasVibratedForEnd by mutableStateOf(false)

    private var distanceMeters by mutableDoubleStateOf(0.0)
    private var currentHeartRate by mutableIntStateOf(0)
    private var avgHeartRate by mutableIntStateOf(0)
    private var maxHeartRate by mutableIntStateOf(0)
    private var maxSpeedMps by mutableFloatStateOf(0f)

    private var hrSum: Long = 0L
    private var hrCount: Int = 0

    private var myPlayerId by mutableStateOf("p_0")
    private var myPlayerName by mutableStateOf("손흥민")
    private var roomCode by mutableStateOf("")

    private val recordedGpsPoints = mutableListOf<GpsPoint>()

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

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var heartRateSensor: Sensor? = null
    private var lastLocation: Location? = null

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val locOk = (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        val bodyOk = permissions[Manifest.permission.BODY_SENSORS] == true
        if (locOk && isTimerRunning) startGps()
        if (bodyOk && isTimerRunning) startHeartRate()
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            if (location.accuracy > 25f) return

            if (location.speed > maxSpeedMps && location.speed < 13f) {
                maxSpeedMps = location.speed
            }

            val point = GpsPoint(
                latitude = location.latitude,
                longitude = location.longitude,
                timestamp = System.currentTimeMillis(),
                speed = location.speed
            )
            synchronized(recordedGpsPoints) {
                recordedGpsPoints.add(point)
            }

            lastLocation?.let { prev ->
                val dist = prev.distanceTo(location).toDouble()
                if (dist in 0.3..25.0) {
                    distanceMeters += dist
                    sendTelemetryToPhone()
                    val pointsCopy = synchronized(recordedGpsPoints) { recordedGpsPoints.toList() }
                    sendGpsPathToPhone(myPlayerId, pointsCopy)
                }
            }
            lastLocation = location
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        heartRateSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE)
        Wearable.getMessageClient(this).addListener(this)

        setContent {
            WearAppUI(
                elapsedSeconds = elapsedTimeSeconds,
                gameDurationMinutes = gameDurationMinutes,
                isRunning = isTimerRunning,
                matchEndedBanner = matchEndedBanner,
                distanceMeters = distanceMeters,
                currentHeartRate = currentHeartRate,
                myPlayerName = myPlayerName,
                roomCode = roomCode,
                teams = teams,
                players = players,
                onToggleTimer = { toggleTimerFromWatch() },
                onSendEvent = { playerId, eventType ->
                    vibrateShort()
                    sendEventToPhone(playerId, eventType)
                },
                onUndoEvent = {
                    vibrateShort()
                    sendSimpleMessage(MessageType.UNDO_EVENT, "")
                },
                onSyncNow = {
                    sendTelemetryToPhone()
                    val pointsCopy = synchronized(recordedGpsPoints) { recordedGpsPoints.toList() }
                    if (pointsCopy.isNotEmpty()) sendGpsPathToPhone(myPlayerId, pointsCopy)
                }
            )
        }
    }

    private fun toggleTimerFromWatch() {
        vibrateShort()
        val nextRunning = !isTimerRunning
        isTimerRunning = nextRunning
        if (nextRunning) {
            matchEndedBanner = false
            hasVibratedForEnd = false
            startSensorsWithPermissionCheck()
        } else {
            stopSensors()
        }
        sendSimpleMessage(MessageType.TIMER_TOGGLE, if (nextRunning) "START" else "PAUSE")
    }

    private fun startSensorsWithPermissionCheck() {
        val needed = mutableListOf<String>()
        val fineOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val bodyOk = ContextCompat.checkSelfPermission(this, Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED

        if (fineOk || coarseOk) startGps() else {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (bodyOk) startHeartRate() else {
            needed.add(Manifest.permission.BODY_SENSORS)
        }
        if (needed.isNotEmpty()) {
            requestPermissionLauncher.launch(needed.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGps() {
        try {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L).build()
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (e: Exception) {
            Log.e("WearWatch", "Location error", e)
        }
    }

    private fun startHeartRate() {
        try {
            heartRateSensor?.let { sensor ->
                sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        } catch (e: Exception) {
            Log.e("WearWatch", "HR sensor error", e)
        }
    }

    private fun stopSensors() {
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {}
        try {
            sensorManager.unregisterListener(this)
        } catch (_: Exception) {}
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_HEART_RATE) {
            val bpm = event.values.firstOrNull()?.toInt() ?: return
            if (bpm in 40..230) {
                currentHeartRate = bpm
                hrSum += bpm
                hrCount += 1
                avgHeartRate = (hrSum / hrCount).toInt()
                if (bpm > maxHeartRate) maxHeartRate = bpm
                // Broadcast telemetry every 5 HR readings to conserve battery
                if (hrCount % 5 == 0) {
                    sendTelemetryToPhone()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun vibrateShort() {
        vibratePattern(longArrayOf(0, 45))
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

    private fun sendEventToPhone(playerId: String, eventType: String) {
        sendSimpleMessage(MessageType.RECORD_EVENT, "$playerId:$eventType")
    }

    private fun sendTelemetryToPhone() {
        val telemetry = WatchTelemetry(
            playerId = myPlayerId,
            distanceMeters = distanceMeters,
            currentHeartRate = currentHeartRate,
            avgHeartRate = avgHeartRate,
            maxHeartRate = maxHeartRate,
            maxSpeedMps = maxSpeedMps
        )
        sendSimpleMessage(MessageType.UPDATE_TELEMETRY, json.encodeToString(telemetry))
    }

    private fun sendGpsPathToPhone(playerId: String, points: List<GpsPoint>) {
        val pointsJson = json.encodeToString(points)
        sendSimpleMessage(MessageType.UPDATE_GPS_PATH, "$playerId|$pointsJson")
    }

    override fun onMessageReceived(event: MessageEvent) {
        val dataStr = String(event.data, Charsets.UTF_8)
        try {
            val msg = json.decodeFromString<WearableMessage>(dataStr)
            if (msg.type == MessageType.SYNC_STATE) {
                val state = json.decodeFromString<MatchState>(msg.payloadJson)
                val prevSeconds = elapsedTimeSeconds
                elapsedTimeSeconds = state.elapsedTimeSeconds
                gameDurationMinutes = state.settings.gameDurationMinutes
                roomCode = state.roomCode

                // Reset local counters when match resets
                if (prevSeconds > 0 && state.elapsedTimeSeconds == 0 && !state.isTimerRunning) {
                    distanceMeters = 0.0
                    currentHeartRate = 0
                    avgHeartRate = 0
                    maxHeartRate = 0
                    maxSpeedMps = 0f
                    hrSum = 0L
                    hrCount = 0
                    hasVibratedForEnd = false
                    matchEndedBanner = false
                    synchronized(recordedGpsPoints) { recordedGpsPoints.clear() }
                }

                // Check match duration completion -> vibrate strongly!
                val targetSec = gameDurationMinutes * 60
                if (targetSec > 0 && elapsedTimeSeconds >= targetSec && !hasVibratedForEnd) {
                    hasVibratedForEnd = true
                    matchEndedBanner = true
                    vibrateMatchEnded()
                }

                val wasRunning = isTimerRunning
                isTimerRunning = state.isTimerRunning
                if (!wasRunning && isTimerRunning) {
                    startSensorsWithPermissionCheck()
                } else if (wasRunning && !isTimerRunning) {
                    stopSensors()
                }

                if (state.teams.isNotEmpty()) teams = state.teams
                if (state.players.isNotEmpty()) {
                    players = state.players
                    val wearer = players.find { it.id == state.watchWearerPlayerId } ?: players.first()
                    myPlayerId = wearer.id
                    myPlayerName = wearer.name
                }
            }
        } catch (e: Exception) {
            Log.e("WearWatch", "Error parsing sync state", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Wearable.getMessageClient(this).removeListener(this)
        stopSensors()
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
    onSendEvent: (String, String) -> Unit,
    onUndoEvent: () -> Unit,
    onSyncNow: () -> Unit
) {
    val min = elapsedSeconds / 60
    val sec = elapsedSeconds % 60
    val timeStr = "%02d:%02d".format(min, sec)
    val distKm = "%.2fkm".format(distanceMeters / 1000.0)

    // 1 = Team Select, 2 = Player Select, 3 = Goal / Assist Select
    var step by remember { mutableIntStateOf(1) }
    var selectedTeam by remember { mutableStateOf<Team?>(null) }
    var selectedPlayer by remember { mutableStateOf<Player?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(1800L)
            toastMsg = null
        }
    }

    Scaffold {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(top = 14.dp, bottom = 10.dp, start = 10.dp, end = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                // Header: Timer + Distance + Live Heart Rate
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

                // Host Quick Control Bar: Start/Pause + Undo + Sync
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
                            toastMsg = "↩ 최근 기록 취소됨"
                        },
                        colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF334155)),
                        label = { Text("↩ 취소", fontSize = 8.sp, color = Color.White) }
                    )
                    CompactChip(
                        onClick = {
                            onSyncNow()
                            toastMsg = "✅ 전송 완료"
                        },
                        colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF1E293B)),
                        label = { Text("🔄", fontSize = 8.sp, color = Color(0xFF38BDF8)) }
                    )
                }

                if (toastMsg != null) {
                    Text(toastMsg!!, fontSize = 8.sp, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(2.dp))

                when (step) {
                    1 -> {
                        // STEP 1: TEAM SELECTION
                        Text(
                            text = "1. 팀 선택 (${gameDurationMinutes}분)",
                            fontSize = 9.sp,
                            color = Color(0xFF10B981),
                            fontWeight = FontWeight.Bold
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
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                                )
                            }
                        }
                    }

                    2 -> {
                        // STEP 2: PLAYER SELECTION (does NOT overwrite wearer!)
                        val currentTeam = selectedTeam
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CompactChip(
                                onClick = {
                                    step = 1
                                    selectedTeam = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF475569)),
                                label = { Text("◀ 팀", fontSize = 8.sp, color = Color.White) }
                            )
                            Text(
                                text = "${currentTeam?.name?.take(4) ?: "팀"} 선수 선택",
                                fontSize = 9.sp,
                                color = Color(0xFF38BDF8),
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val filtered = players.filter { it.teamId == currentTeam?.id }
                        val displayPlayers = if (filtered.isNotEmpty()) filtered else players

                        ScalingLazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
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
                                            text = "${p.name} (⚽${p.goals} 🅰️${p.assists})",
                                            fontSize = 10.sp,
                                            color = Color.White
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                                )
                            }
                        }
                    }

                    3 -> {
                        // STEP 3: STREAMLINED GOAL / ASSIST RECORDING
                        val p = selectedPlayer
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CompactChip(
                                onClick = {
                                    step = 2
                                    selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF475569)),
                                label = { Text("◀ 선수", fontSize = 8.sp, color = Color.White) }
                            )
                            Text(
                                text = "${p?.name ?: "선수"} 기록",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                            Chip(
                                onClick = {
                                    if (p != null) {
                                        onSendEvent(p.id, "GOAL")
                                        toastMsg = "⚽ ${p.name} 골!"
                                    }
                                    step = 1
                                    selectedTeam = null
                                    selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF10B981)),
                                label = { Text("⚽ 골 (GOAL)", fontSize = 12.sp, fontWeight = FontWeight.Black) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Chip(
                                onClick = {
                                    if (p != null) {
                                        onSendEvent(p.id, "ASSIST")
                                        toastMsg = "🅰️ ${p.name} 어시!"
                                    }
                                    step = 1
                                    selectedTeam = null
                                    selectedPlayer = null
                                },
                                colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF3B82F6)),
                                label = { Text("🅰️ 어시스트", fontSize = 12.sp, fontWeight = FontWeight.Black) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
