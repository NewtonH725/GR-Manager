package com.grmanager.transport.wifi

import com.grmanager.diagnostics.SessionLogBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

sealed interface GrCameraEvent {
    data class BatteryUpdated(val percent: Int) : GrCameraEvent
    data class PhotoCaptured(val dirName: String, val fileName: String) : GrCameraEvent
    data object StorageChanged : GrCameraEvent
    data class RawUnknown(val json: String) : GrCameraEvent
}

class RicohEventSocket(
    private val client: OkHttpClient,
    private val wsUrl: String = "ws://192.168.0.1/v1/changes"
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<GrCameraEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<GrCameraEvent> = _events.asSharedFlow()

    @Volatile
    private var active = false
    private var webSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private val backoffMs = longArrayOf(1000L, 2000L, 5000L)
    private var attempt = 0

    fun start() {
        if (active) return
        active = true
        attempt = 0
        openSocket()
    }

    private fun openSocket() {
        if (!active) return
        val req = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                attempt = 0
                SessionLogBuffer.info("WS", "Connected to $wsUrl")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val event = parseEvent(text)
                if (event is GrCameraEvent.RawUnknown) {
                    SessionLogBuffer.info("WS", "Unknown event: $text")
                }
                _events.tryEmit(event)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                SessionLogBuffer.warn("WS", "WebSocket failure: ${t.message}")
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                SessionLogBuffer.info("WS", "WebSocket closed ($code): $reason")
                if (active) scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (!active) return
        reconnectJob?.cancel()
        val delayMs = backoffMs[attempt.coerceAtMost(backoffMs.lastIndex)]
        attempt++
        reconnectJob = scope.launch {
            delay(delayMs)
            openSocket()
        }
    }

    fun disconnect() {
        active = false
        reconnectJob?.cancel()
        reconnectJob = null
        runCatching { webSocket?.close(1000, "Client disconnect") }
        webSocket = null
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parseEvent(raw: String): GrCameraEvent {
            return runCatching {
                val obj = json.parseToJsonElement(raw).jsonObject
                val battery = obj["battery"]?.jsonPrimitive?.intOrNull
                if (battery != null) {
                    return@runCatching GrCameraEvent.BatteryUpdated(battery)
                }

                val dir = obj["dir"]?.jsonPrimitive?.contentOrNull
                val file = obj["file"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                if (!dir.isNullOrBlank() && !file.isNullOrBlank()) {
                    return@runCatching GrCameraEvent.PhotoCaptured(dir, file)
                }

                if (obj.containsKey("storages") || obj.containsKey("storage")) {
                    return@runCatching GrCameraEvent.StorageChanged
                }

                GrCameraEvent.RawUnknown(raw)
            }.getOrElse {
                GrCameraEvent.RawUnknown(raw)
            }
        }
    }
}
