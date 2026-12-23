package com.ace.pulse

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class Realtime {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MINUTES)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var ws: WebSocket? = null
    @Volatile private var active = false
    @Volatile private var joined = false
    private var scope: CoroutineScope? = null
    private var hbJob: Job? = null
    private var refN = 0

    private val topic = "realtime:pulse-live"

    fun isConnected(): Boolean = joined && ws != null

    fun start() {
        if (active) return
        active = true
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        open()
    }

    fun stop() {
        active = false
        joined = false
        hbJob?.cancel()
        hbJob = null
        try {
            ws?.close(1000, "bye")
        } catch (_: Exception) {
        }
        ws = null
        scope?.cancel()
        scope = null
    }

    private fun pc(table: String): JSONObject = obj("event" to "*", "schema" to "public", "table" to table)

    private fun sendRaw(sock: WebSocket, t: String, event: String, payload: JSONObject, ref: String): Boolean {
        val o = obj("topic" to t, "event" to event, "payload" to payload, "ref" to ref)
        return sock.send(o.toString())
    }

    private fun open() {
        val tok = SB.token
        if (!active || tok == null) return
        val url = SB.RT_URL + "?apikey=" + SB.ANON + "&vsn=1.0.0"
        val req = Request.Builder().url(url).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val uid = SB.uid ?: ""
                val changes = JSONArray()
                    .put(pc("pulse_messages"))
                    .put(pc("pulse_message_reactions"))
                    .put(pc("pulse_chat_members"))
                    .put(pc("pulse_chats"))
                    .put(pc("pulse_chat_settings"))
                    .put(pc("pulse_statuses"))
                    .put(pc("pulse_message_deletions"))
                    .put(pc("pulse_polls"))
                    .put(pc("pulse_poll_votes"))
                val config = obj(
                    "broadcast" to obj("self" to false, "ack" to false),
                    "presence" to obj("key" to uid),
                    "postgres_changes" to changes
                )
                val payload = obj("config" to config, "access_token" to (SB.token ?: tok))
                refN += 1
                sendRaw(webSocket, topic, "phx_join", payload, refN.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handle(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                joined = false
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                joined = false
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (!active) return
        val s = scope ?: return
        s.launch {
            delay(2500)
            if (active && !joined) open()
        }
    }

    private fun handle(text: String) {
        val o = jo(text) ?: return
        val event = o.optString("event")
        val payload = o.optJSONObject("payload") ?: JSONObject()
        when (event) {
            "phx_reply" -> {
                if (payload.optString("status") == "ok" && !joined) {
                    joined = true
                    Store.onRealtimeConnected()
                    val sock = ws
                    if (sock != null) {
                        val uid = SB.uid ?: ""
                        val track = obj("type" to "presence", "event" to "track", "payload" to obj("user_id" to uid, "username" to SB.username))
                        refN += 1
                        sendRaw(sock, topic, "presence", track, refN.toString())
                        startHeartbeat(sock)
                    }
                }
            }
            "postgres_changes" -> Store.onDbEvent(payload)
            "broadcast" -> Store.onBroadcast(payload)
            "presence_state" -> Store.onPresence(payload, null)
            "presence_diff" -> Store.onPresence(null, payload)
            else -> {}
        }
    }

    private fun startHeartbeat(sock: WebSocket) {
        hbJob?.cancel()
        hbJob = scope?.launch {
            while (active) {
                delay(25000)
                val hb = obj("topic" to "phoenix", "event" to "heartbeat", "payload" to JSONObject(), "ref" to "hb")
                val ok = try {
                    sock.send(hb.toString())
                } catch (_: Exception) {
                    false
                }
                if (!ok) {
                    joined = false
                    scheduleReconnect()
                    break
                }
            }
        }
    }

    fun sendCall(chatId: String, callId: String, kind: String, action: String, fromName: String) {
        val sock = ws ?: return
        if (!joined) return
        val uid = SB.uid ?: return
        val inner = obj("chat_id" to chatId, "call_id" to callId, "kind" to kind, "action" to action, "from" to uid, "name" to fromName)
        val payload = obj("type" to "broadcast", "event" to "call", "payload" to inner)
        refN += 1
        try {
            sendRaw(sock, topic, "broadcast", payload, refN.toString())
        } catch (_: Exception) {
        }
    }

    fun sendTyping(chatId: String) {
        val sock = ws ?: return
        if (!joined) return
        val uid = SB.uid ?: return
        val inner = obj("chat_id" to chatId, "user_id" to uid, "name" to (SB.displayName.ifBlank { SB.username }))
        val payload = obj("type" to "broadcast", "event" to "typing", "payload" to inner)
        refN += 1
        try {
            sendRaw(sock, topic, "broadcast", payload, refN.toString())
        } catch (_: Exception) {
        }
    }
}
