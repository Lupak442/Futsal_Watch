package com.example.futsalwatch.data.connectivity

import android.content.Context
import android.util.Log
import com.example.futsalwatch.data.model.EventType
import com.example.futsalwatch.data.model.GpsPoint
import com.example.futsalwatch.data.model.MessageType
import com.example.futsalwatch.data.model.WatchTelemetry
import com.example.futsalwatch.data.model.WearableMessage
import com.google.android.gms.wearable.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

sealed class WearableEvent {
    data class EventRecorded(val playerId: String, val eventType: EventType, val assistPlayerId: String? = null) : WearableEvent()
    data object UndoRequested : WearableEvent()
    data class TimerToggled(val action: String) : WearableEvent()
    data class DistanceUpdated(val playerId: String, val distanceMeters: Double) : WearableEvent()
    data class TelemetryUpdated(val telemetry: WatchTelemetry) : WearableEvent()
    data class GpsPathReceived(val playerId: String, val points: List<GpsPoint>) : WearableEvent()
    data class DeviceConnected(val nodeName: String) : WearableEvent()
}

class WearableSyncManager(private val context: Context) : MessageClient.OnMessageReceivedListener {

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(Dispatchers.IO)

    private val _events = MutableSharedFlow<WearableEvent>()
    val events: SharedFlow<WearableEvent> = _events

    init {
        Wearable.getMessageClient(context).addListener(this)
    }

    fun release() {
        Wearable.getMessageClient(context).removeListener(this)
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val path = messageEvent.path
        val dataStr = String(messageEvent.data, Charsets.UTF_8)
        Log.d("WearableSyncManager", "Received message from path $path: $dataStr")

        try {
            val msg = json.decodeFromString<WearableMessage>(dataStr)
            when (msg.type) {
                MessageType.RECORD_EVENT -> {
                    val parts = msg.payloadJson.split(":")
                    if (parts.size >= 2) {
                        val playerId = parts[0]
                        val eventType = EventType.valueOf(parts[1])
                        val assistId = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
                        scope.launch {
                            _events.emit(WearableEvent.EventRecorded(playerId, eventType, assistId))
                        }
                    }
                }
                MessageType.UNDO_EVENT -> {
                    scope.launch {
                        _events.emit(WearableEvent.UndoRequested)
                    }
                }
                MessageType.TIMER_TOGGLE -> {
                    scope.launch {
                        _events.emit(WearableEvent.TimerToggled(msg.payloadJson.ifBlank { "TOGGLE" }))
                    }
                }
                MessageType.UPDATE_DISTANCE -> {
                    val parts = msg.payloadJson.split(":")
                    if (parts.size >= 2) {
                        val playerId = parts[0]
                        val dist = parts[1].toDoubleOrNull() ?: 0.0
                        scope.launch {
                            _events.emit(WearableEvent.DistanceUpdated(playerId, dist))
                        }
                    }
                }
                MessageType.UPDATE_TELEMETRY -> {
                    val telemetry = json.decodeFromString<WatchTelemetry>(msg.payloadJson)
                    scope.launch {
                        _events.emit(WearableEvent.TelemetryUpdated(telemetry))
                    }
                }
                MessageType.UPDATE_GPS_PATH -> {
                    val parts = msg.payloadJson.split("|")
                    if (parts.size >= 2) {
                        val playerId = parts[0]
                        val points = json.decodeFromString<List<GpsPoint>>(parts[1])
                        scope.launch {
                            _events.emit(WearableEvent.GpsPathReceived(playerId, points))
                        }
                    }
                }
                else -> {}
            }
        } catch (e: Exception) {
            Log.e("WearableSyncManager", "Error parsing wearable message", e)
        }
    }

    suspend fun getConnectedDeviceNames(): List<String> {
        return try {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            nodes.map { it.displayName }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun requestWatchSync() {
        scope.launch {
            try {
                val nodes: List<Node> = Wearable.getNodeClient(context).connectedNodes.await()
                val message = json.encodeToString(WearableMessage(MessageType.REQUEST_SYNC, ""))
                val bytes = message.toByteArray(Charsets.UTF_8)
                for (node in nodes) {
                    Wearable.getMessageClient(context).sendMessage(node.id, "/futsal_sync", bytes).await()
                }
            } catch (e: Exception) {
                Log.e("WearableSyncManager", "Failed to request watch sync", e)
            }
        }
    }

    fun broadcastMatchState(stateJson: String) {
        scope.launch {
            try {
                val nodes: List<Node> = Wearable.getNodeClient(context).connectedNodes.await()
                val message = json.encodeToString(WearableMessage(MessageType.SYNC_STATE, stateJson))
                val bytes = message.toByteArray(Charsets.UTF_8)
                for (node in nodes) {
                    Wearable.getMessageClient(context).sendMessage(node.id, "/futsal_sync", bytes).await()
                }
            } catch (e: Exception) {
                Log.e("WearableSyncManager", "Failed to broadcast to Wear OS", e)
            }
        }
    }
}
