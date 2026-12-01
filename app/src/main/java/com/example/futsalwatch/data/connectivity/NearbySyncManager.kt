package com.example.futsalwatch.data.connectivity

import android.content.Context
import android.util.Log
import com.example.futsalwatch.data.model.GpsPoint
import com.example.futsalwatch.data.model.MessageType
import com.example.futsalwatch.data.model.WearableMessage
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class NearbySyncManager(private val context: Context) {

    private val SERVICE_ID = "com.example.futsalwatch.NEARBY_MATCH"
    private val connectionsClient = Nearby.getConnectionsClient(context)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(Dispatchers.IO)

    private val connectedEndpoints = mutableSetOf<String>()

    private val _p2pDistanceUpdates = MutableSharedFlow<Pair<String, Double>>()
    val p2pDistanceUpdates: SharedFlow<Pair<String, Double>> = _p2pDistanceUpdates

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type == Payload.Type.BYTES) {
                val bytes = payload.asBytes() ?: return
                val dataStr = String(bytes, Charsets.UTF_8)
                try {
                    val msg = json.decodeFromString<WearableMessage>(dataStr)
                    if (msg.type == MessageType.UPDATE_DISTANCE) {
                        val parts = msg.payloadJson.split(":")
                        if (parts.size >= 2) {
                            val name = parts[0]
                            val dist = parts[1].toDoubleOrNull() ?: 0.0
                            scope.launch {
                                _p2pDistanceUpdates.emit(Pair(name, dist))
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("NearbySyncManager", "Error parsing payload", e)
                }
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            // Automatically accept connection for futsal match
            connectionsClient.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                connectedEndpoints.add(endpointId)
                Log.d("NearbySyncManager", "Connected to $endpointId")
            }
        }

        override fun onDisconnected(endpointId: String) {
            connectedEndpoints.remove(endpointId)
            Log.d("NearbySyncManager", "Disconnected from $endpointId")
        }
    }

    fun startAdvertisingHost(hostName: String) {
        val advertisingOptions = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_STAR)
            .build()

        connectionsClient.startAdvertising(
            hostName,
            SERVICE_ID,
            connectionLifecycleCallback,
            advertisingOptions
        ).addOnSuccessListener {
            Log.d("NearbySyncManager", "Started Advertising Host")
        }.addOnFailureListener {
            Log.e("NearbySyncManager", "Failed to start advertising", it)
        }
    }

    fun startDiscoveringClient(clientName: String) {
        val discoveryOptions = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_STAR)
            .build()

        connectionsClient.startDiscovery(
            SERVICE_ID,
            object : EndpointDiscoveryCallback() {
                override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                    connectionsClient.requestConnection(clientName, endpointId, connectionLifecycleCallback)
                }

                override fun onEndpointLost(endpointId: String) {}
            },
            discoveryOptions
        )
    }

    fun sendDistanceUpdate(playerName: String, distanceMeters: Double) {
        val msg = WearableMessage(
            type = MessageType.UPDATE_DISTANCE,
            payloadJson = "$playerName:$distanceMeters"
        )
        val bytes = json.encodeToString(msg).toByteArray(Charsets.UTF_8)
        val payload = Payload.fromBytes(bytes)
        for (endpoint in connectedEndpoints) {
            connectionsClient.sendPayload(endpoint, payload)
        }
    }

    fun stopAll() {
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()
        connectedEndpoints.clear()
    }
}
