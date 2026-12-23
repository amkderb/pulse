package com.ace.pulse

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

sealed class Nav {
    object Home : Nav()
    data class Chat(val id: String) : Nav()
    data class ChatInfo(val id: String) : Nav()
    data class StatusView(val userId: String) : Nav()
    object NewGroup : Nav()
    object Starred : Nav()
    object Blocked : Nav()
    object Reminders : Nav()
    object Folders : Nav()
    object QuickReplies : Nav()
}

data class ScheduledMsg(val id: String, val chatId: String, val body: String, val at: Long, val replyTo: String? = null)

data class MsgReminder(val id: String, val chatId: String, val chatTitle: String, val text: String, val at: Long)

data class BroadcastList(val name: String, val ids: List<String>)

data class ChatFolder(val id: String, val name: String, val chatIds: List<String>)

data class CallInfo(
    val callId: String,
    val chatId: String,
    val kind: String,
    val outgoing: Boolean,
    val peerName: String,
    val status: String,
    val startedAt: Long
)

object Store {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    val realtime = Realtime()

    var loggedIn by mutableStateOf(SB.loggedIn)
    var started = false
    var tab by mutableStateOf(0)
    var nav by mutableStateOf<Nav>(Nav.Home)
    var me by mutableStateOf<MeProfile?>(null)
    val chats = mutableStateListOf<Chat>()
    val statuses = mutableStateListOf<StatusItem>()
    val users = mutableStateMapOf<String, User>()
    val online = mutableStateMapOf<String, Boolean>()
    val typing = mutableStateMapOf<String, TypingInfo>()
    val drafts = mutableStateMapOf<String, String>()
    val scheduled = mutableStateListOf<ScheduledMsg>()
    val reminders = mutableStateListOf<MsgReminder>()
    val broadcastLists = mutableStateListOf<BroadcastList>()
    val folders = mutableStateListOf<ChatFolder>()
    val quickReplies = mutableStateListOf<String>()
    val nicknames = mutableStateMapOf<String, String>()
    var call by mutableStateOf<CallInfo?>(null)
    var openUnread by mutableStateOf(0)
    var textSize by mutableStateOf("default")
    val msgFontSize: TextUnit get() = when (textSize) { "small" -> 13.sp; "large" -> 18.sp; else -> 15.sp }
    val manualUnread = mutableSetOf<String>()
    var openChatId by mutableStateOf<String?>(null)
    val openMessages = mutableStateListOf<Message>()
    var loadingChat by mutableStateOf(false)
    val unlocked = mutableStateMapOf<String, Boolean>()
    var locked by mutableStateOf(false)
    var rtConnected by mutableStateOf(false)
    var pendingOpenChat: String? = null
    var busy by mutableStateOf(false)

    private var pollJob: Job? = null
    private var chatsJob: Job? = null
    private var statusJob: Job? = null

    val prefs get() = SB.prefs
    val appLockOn: Boolean get() = prefs.getBoolean("app_lock", false)
    val appPinHash: String? get() = prefs.getString("app_pin", null)

    fun onLoggedIn() {
        locked = appLockOn
        nav = Nav.Home
        tab = 0
        loggedIn = true
        boot()
    }

    fun boot() {
        if (!SB.loggedIn) return
        textSize = prefs.getString("text_size", "default") ?: "default"
        loadScheduled()
        loadReminders()
        loadBroadcastLists()
        loadFolders()
        loadQuickReplies()
        loadNicknames()
        if (started) return
        started = true
        realtime.start()
        scope.launch {
            refreshAll()
            loadStatuses()
            withContext(Dispatchers.IO) { SB.touch() }
        }
        startPolling()
        PulseService.start(SB.appCtx)
    }

    fun ensureBackground() {
        if (!SB.loggedIn) return
        if (!started) {
            started = true
            realtime.start()
            startPolling()
        }
        scope.launch {
            refreshAll()
            loadStatuses()
        }
    }

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (isActive && SB.loggedIn) {
                delay(10000)
                try {
                    withContext(Dispatchers.IO) { SB.touch() }
                    refreshAll()
                    openChatId?.let { loadOpen(it, true) }
                    ensureBackgroundTick()
                    checkScheduled()
                    checkReminders()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun ensureBackgroundTick() {
        // respond to typing timeouts even without recomposition
        val now = System.currentTimeMillis()
        val stale = typing.filterValues { now - it.at > 6000 }.keys.toList()
        for (k in stale) typing.remove(k)
    }

    fun onLoggedOut() {
        started = false
        realtime.stop()
        pollJob?.cancel()
        pollJob = null
        PulseService.stop(SB.appCtx)
        chats.clear()
        statuses.clear()
        openMessages.clear()
        users.clear()
        online.clear()
        typing.clear()
        drafts.clear()
        manualUnread.clear()
        unlocked.clear()
        scheduled.clear()
        broadcastLists.clear()
        folders.clear()
        quickReplies.clear()
        openUnread = 0
        openChatId = null
        me = null
        locked = false
        rtConnected = false
        nav = Nav.Home
        tab = 0
        SB.clearSession()
        loggedIn = false
    }

    suspend fun refreshAll() {
        if (!SB.loggedIn) return
        try {
            val p = withContext(Dispatchers.IO) { SB.loadProfile() }
            if (p != null) me = p
            val list = applyManualUnread(withContext(Dispatchers.IO) { SB.chatList() })
            chats.clear()
            chats.addAll(list)
            for (c in list) {
                for (m in c.members) {
                    val existing = users[m.id]
                    users[m.id] = m.copy(isContact = true, blockedByMe = existing?.blockedByMe ?: m.blockedByMe)
                }
            }
            val my = me
            if (my != null) {
                val self = users[SB.uid]
                if (self != null) users[SB.uid!!] = self.copy(displayName = my.displayName, avatarPath = my.avatarPath, username = my.username)
            }
            val needDeliver = list.filter { it.unread > 0 && it.lastMessage?.senderId != SB.uid }.map { it.id }
            if (needDeliver.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    for (cid in needDeliver) {
                        try {
                            SB.markDelivered(cid)
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    fun refreshChatsSoon() {
        if (chatsJob?.isActive == true) return
        chatsJob = scope.launch {
            delay(450)
            refreshChats()
        }
    }

    suspend fun refreshChats() {
        if (!SB.loggedIn) return
        try {
            val list = applyManualUnread(withContext(Dispatchers.IO) { SB.chatList() })
            chats.clear()
            chats.addAll(list)
            for (c in list) for (m in c.members) users[m.id] = m.copy(isContact = true, blockedByMe = users[m.id]?.blockedByMe ?: m.blockedByMe)
            val my = me
            if (my != null) {
                val self = users[SB.uid]
                if (self != null) users[SB.uid!!] = self.copy(displayName = my.displayName, avatarPath = my.avatarPath, username = my.username)
            }
        } catch (_: Exception) {
        }
    }

    suspend fun loadStatuses() {
        if (!SB.loggedIn) return
        try {
            val list = withContext(Dispatchers.IO) { SB.loadStatuses() }
            statuses.clear()
            statuses.addAll(list)
            val missing = list.map { it.userId }.distinct().filter { !users.containsKey(it) }
            if (missing.isNotEmpty()) {
                val us = withContext(Dispatchers.IO) { SB.usersByIds(missing) }
                for (u in us) users[u.id] = u
            }
        } catch (_: Exception) {
        }
    }

    fun refreshStatusesSoon() {
        if (statusJob?.isActive == true) return
        statusJob = scope.launch {
            delay(400)
            loadStatuses()
        }
    }

    fun openChat(id: String) {
        openUnread = chats.firstOrNull { it.id == id }?.unread ?: 0
        openChatId = id
        nav = Nav.Chat(id)
        openMessages.clear()
        loadingChat = true
        scope.launch {
            loadOpen(id, false)
            markRead(id)
        }
    }

    suspend fun loadOpen(id: String, silent: Boolean) {
        try {
            val cleared = parseTs(chats.firstOrNull { it.id == id }?.clearedBefore)
            val list = withContext(Dispatchers.IO) { SB.loadMessages(id) }.filter { cleared <= 0L || parseTs(it.createdAt) > cleared }
            if (openChatId == id) {
                openMessages.clear()
                openMessages.addAll(list)
                loadingChat = false
            }
        } catch (e: Exception) {
            loadingChat = false
            if (!silent) toast(SB.appCtx, e.message ?: "Could not load messages")
        }
    }

    fun closeChat() {
        openUnread = 0
        openChatId = null
        nav = Nav.Home
        refreshChatsSoon()
    }

    private fun applyManualUnread(list: List<Chat>): List<Chat> {
        if (manualUnread.isEmpty()) return list
        return list.map { if (it.id in manualUnread && it.unread == 0) it.copy(unread = 1) else it }
    }

    fun markRead(chatId: String) {
        manualUnread.remove(chatId)
        val idx = chats.indexOfFirst { it.id == chatId }
        if (idx >= 0) chats[idx] = chats[idx].copy(unread = 0, lastReadAt = nowIso())
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.markRead(chatId) }
            } catch (_: Exception) {
            }
        }
    }

    fun send(
        chatId: String,
        kind: String,
        body: String,
        mediaPath: String? = null,
        mime: String? = null,
        fileName: String? = null,
        size: Long = 0,
        durMs: Int = 0,
        waveform: String? = null,
        replyTo: String? = null,
        forwarded: Boolean = false,
        onDone: (String?) -> Unit = {}
    ) {
        scope.launch {
            try {
                val m = withContext(Dispatchers.IO) {
                    SB.sendMessage(chatId, kind, body, mediaPath, mime, fileName, size, durMs, waveform, replyTo, forwarded, UUID.randomUUID().toString())
                }
                if (openChatId == chatId && openMessages.none { it.id == m.id }) openMessages.add(m)
                if (openChatId == chatId) openUnread = 0
                refreshChatsSoon()
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Not sent")
            }
        }
    }

    fun sendMedia(
        chatId: String,
        kind: String,
        bytes: ByteArray,
        mime: String,
        name: String,
        durMs: Int = 0,
        waveform: String? = null,
        replyTo: String? = null,
        onDone: (String?) -> Unit = {}
    ) {
        scope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    val safe = name.replace("[^A-Za-z0-9._-]".toRegex(), "_").take(60).ifBlank { "file" }
                    val p = "chats/$chatId/${UUID.randomUUID()}_$safe"
                    SB.upload(p, bytes, mime)
                    p
                }
                send(chatId, kind, "", onDone = onDone, mediaPath = path, mime = mime, fileName = name, size = bytes.size.toLong(), durMs = durMs, waveform = waveform, replyTo = replyTo)
            } catch (e: Exception) {
                onDone(e.message ?: "Upload failed")
            }
        }
    }

    fun forward(messageId: String, targetChatId: String, onDone: (String?) -> Unit = {}) {
        val msg = openMessages.firstOrNull { it.id == messageId }
        if (msg == null) {
            onDone("Message not found")
            return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    var path = msg.mediaPath
                    if (path != null && msg.kind != "gif") {
                        val bytes = SB.download(path)
                        val name = msg.mediaName ?: "file"
                        val newPath = "chats/$targetChatId/${UUID.randomUUID()}_$name"
                        SB.upload(newPath, bytes, msg.mediaMime ?: "application/octet-stream")
                        path = newPath
                    }
                    SB.sendMessage(targetChatId, msg.kind, msg.body, path, msg.mediaMime, msg.mediaName, msg.mediaSize, msg.mediaDurationMs, msg.mediaWaveform, null, true, UUID.randomUUID().toString())
                }
                refreshChatsSoon()
                toast(SB.appCtx, "Forwarded")
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Forward failed")
            }
        }
    }

    fun deleteMessage(chatId: String, msg: Message, forAll: Boolean) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (forAll) SB.deleteForAll(msg.id) else SB.deleteForMe(msg.id)
                }
                if (openChatId == chatId) {
                    if (forAll) {
                        val idx = openMessages.indexOfFirst { it.id == msg.id }
                        if (idx >= 0) openMessages[idx] = openMessages[idx].copy(deletedForAll = true, body = "", mediaPath = null, mediaName = null)
                    } else {
                        openMessages.removeAll { it.id == msg.id }
                    }
                }
                refreshChatsSoon()
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Delete failed")
            }
        }
    }

    fun editMessage(chatId: String, id: String, body: String) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.editMessage(id, body) }
                if (openChatId == chatId) {
                    val idx = openMessages.indexOfFirst { it.id == id }
                    if (idx >= 0) openMessages[idx] = openMessages[idx].copy(body = body, editedAt = nowIso())
                }
                refreshChatsSoon()
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Edit failed")
            }
        }
    }

    fun react(chatId: String, msg: Message, emoji: String) {
        val mine = msg.reactions.any { it.userId == SB.uid && it.emoji == emoji }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.setReaction(msg.id, emoji, mine) }
                if (openChatId == chatId) {
                    val idx = openMessages.indexOfFirst { it.id == msg.id }
                    if (idx >= 0) {
                        val cur = openMessages[idx]
                        val list = cur.reactions.filterNot { it.userId == SB.uid }.toMutableList()
                        if (!mine) list.add(Reaction(cur.id, SB.uid ?: "", emoji))
                        openMessages[idx] = cur.copy(reactions = list)
                    }
                }
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Reaction failed")
            }
        }
    }

    fun star(chatId: String, msg: Message) {
        val on = !msg.starred
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.toggleStar(msg.id, on) }
                if (openChatId == chatId) {
                    val idx = openMessages.indexOfFirst { it.id == msg.id }
                    if (idx >= 0) openMessages[idx] = openMessages[idx].copy(starred = on)
                }
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Star failed")
            }
        }
    }

    fun sendPoll(chatId: String, question: String, options: List<String>, onDone: (String?) -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.sendPoll(chatId, question, options) }
                if (openChatId == chatId) loadOpen(chatId, true)
                refreshChatsSoon()
                onDone(null)
            } catch (e: Exception) {
                android.util.Log.e("Pulse", "sendPoll failed: " + (e.message ?: e.javaClass.simpleName), e)
                onDone(e.message ?: "Could not create poll")
            }
        }
    }

    fun votePoll(chatId: String, pollId: String, optionIdx: Int) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.votePoll(pollId, optionIdx) }
                if (openChatId == chatId) loadOpen(chatId, true)
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Vote failed")
            }
        }
    }

    fun pinMessage(chatId: String, messageId: String?) {
        updateChat(chatId) { it.copy(pinnedMessageId = messageId) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.patchSettings(chatId, obj("pinned_message_id" to messageId)) }
                refreshChatsSoon()
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Could not pin")
            }
        }
    }

    fun markUnread(chat: Chat) {
        val lm = chat.lastMessage ?: return
        val at = isoFrom((parseTs(lm.createdAt) - 1000L).coerceAtLeast(0L))
        manualUnread.add(chat.id)
        updateChat(chat.id) { it.copy(unread = 1, lastReadAt = at) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.patchSettings(chat.id, obj("last_read_at" to at)) }
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Could not mark unread")
            }
        }
    }

    fun uploadGroupIcon(chatId: String, bytes: ByteArray, mime: String, onDone: (String?) -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.uploadGroupIcon(chatId, bytes, mime) }
                refreshChatsSoon()
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Upload failed")
            }
        }
    }

    fun deleteAccount(onDone: (String?) -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.deleteAccount() }
                onLoggedOut()
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Could not delete account")
            }
        }
    }

    fun joinGroup(code: String, onDone: (String?) -> Unit = {}) {
        scope.launch {
            try {
                val cid = withContext(Dispatchers.IO) { SB.joinGroup(code) }
                refreshChats()
                openChat(cid)
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Could not join group")
            }
        }
    }

    private fun loadScheduled() {
        try {
            val arr = ja(prefs.getString("scheduled_msgs", "[]"))
            val list = ArrayList<ScheduledMsg>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.s("id"); val chatId = o.s("chat_id"); val body = o.s("body"); val at = o.optLong("at", 0L)
                if (id.isNotBlank() && chatId.isNotBlank() && body.isNotBlank() && at > 0L) list.add(ScheduledMsg(id, chatId, body, at, o.sn("reply_to")))
            }
            scheduled.clear()
            scheduled.addAll(list)
        } catch (_: Exception) {
        }
    }

    private fun persistScheduled() {
        try {
            val arr = JSONArray()
            for (s in scheduled) arr.put(obj("id" to s.id, "chat_id" to s.chatId, "body" to s.body, "at" to s.at, "reply_to" to s.replyTo))
            prefs.edit().putString("scheduled_msgs", arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun scheduleMessage(chatId: String, body: String, at: Long, replyTo: String? = null) {
        scheduled.add(ScheduledMsg(UUID.randomUUID().toString(), chatId, body, at, replyTo))
        persistScheduled()
    }

    fun cancelScheduled(id: String) {
        scheduled.removeAll { it.id == id }
        persistScheduled()
    }

    fun chooseTextSize(v: String) {
        textSize = v
        prefs.edit().putString("text_size", v).apply()
    }

    private fun checkScheduled() {
        if (scheduled.isEmpty()) return
        val now = System.currentTimeMillis()
        val due = scheduled.filter { it.at <= now }
        if (due.isEmpty()) return
        for (s in due) {
            scheduled.removeAll { it.id == s.id }
            send(s.chatId, "text", s.body, replyTo = s.replyTo) { err -> if (err != null) toast(SB.appCtx, "Scheduled message not sent: " + err) }
        }
        persistScheduled()
    }

    private fun loadReminders() {
        try {
            val arr = ja(prefs.getString("msg_reminders", "[]"))
            val list = ArrayList<MsgReminder>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.s("id"); val chatId = o.s("chat_id"); val text = o.s("text"); val at = o.optLong("at", 0L)
                if (id.isNotBlank() && chatId.isNotBlank() && text.isNotBlank() && at > 0L) list.add(MsgReminder(id, chatId, o.s("title"), text, at))
            }
            reminders.clear()
            reminders.addAll(list)
        } catch (_: Exception) {
        }
    }

    private fun persistReminders() {
        try {
            val arr = JSONArray()
            for (r in reminders) arr.put(obj("id" to r.id, "chat_id" to r.chatId, "title" to r.chatTitle, "text" to r.text, "at" to r.at))
            prefs.edit().putString("msg_reminders", arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun addReminder(chatId: String, chatTitle: String, text: String, at: Long) {
        val body = text.trim().ifBlank { "[message]" }
        reminders.add(MsgReminder(UUID.randomUUID().toString(), chatId, chatTitle, body.take(160), at))
        persistReminders()
    }

    fun cancelReminder(id: String) {
        reminders.removeAll { it.id == id }
        persistReminders()
    }

    private fun checkReminders() {
        if (reminders.isEmpty()) return
        val now = System.currentTimeMillis()
        val due = reminders.filter { it.at <= now }
        if (due.isEmpty()) return
        for (r in due) {
            reminders.removeAll { it.id == r.id }
            try {
                Notify.message(SB.appCtx, r.chatId, "Reminder · " + r.chatTitle, r.text)
                android.util.Log.i("Pulse", "reminder fired " + r.id)
            } catch (_: Exception) {
            }
        }
        persistReminders()
    }

    private fun loadBroadcastLists() {
        try {
            val arr = ja(prefs.getString("broadcast_lists", "[]"))
            val list = ArrayList<BroadcastList>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.s("name")
                val idArr = o.optJSONArray("ids") ?: JSONArray()
                val ids = ArrayList<String>()
                for (j in 0 until idArr.length()) {
                    val id = idArr.optString(j, "")
                    if (id.isNotBlank()) ids.add(id)
                }
                if (name.isNotBlank() && ids.isNotEmpty()) list.add(BroadcastList(name, ids))
            }
            broadcastLists.clear()
            broadcastLists.addAll(list)
        } catch (_: Exception) {
        }
    }

    private fun persistBroadcastLists() {
        try {
            val arr = JSONArray()
            for (l in broadcastLists) {
                val ids = JSONArray()
                l.ids.forEach { ids.put(it) }
                arr.put(obj("name" to l.name, "ids" to ids))
            }
            prefs.edit().putString("broadcast_lists", arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun saveBroadcastList(name: String, ids: List<String>) {
        broadcastLists.removeAll { it.name.equals(name, true) }
        broadcastLists.add(BroadcastList(name, ids))
        persistBroadcastLists()
    }

    private fun loadFolders() {
        try {
            val arr = ja(prefs.getString("chat_folders", "[]"))
            val list = ArrayList<ChatFolder>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.s("name")
                val id = o.s("id").ifBlank { "f" + i }
                val idArr = o.optJSONArray("ids") ?: JSONArray()
                val ids = ArrayList<String>()
                for (j in 0 until idArr.length()) {
                    val cid = idArr.optString(j, "")
                    if (cid.isNotBlank()) ids.add(cid)
                }
                if (name.isNotBlank() && ids.isNotEmpty()) list.add(ChatFolder(id, name, ids))
            }
            folders.clear()
            folders.addAll(list)
        } catch (_: Exception) {
        }
    }

    private fun persistFolders() {
        try {
            val arr = JSONArray()
            for (f in folders) {
                val ids = JSONArray()
                f.chatIds.forEach { ids.put(it) }
                arr.put(obj("id" to f.id, "name" to f.name, "ids" to ids))
            }
            prefs.edit().putString("chat_folders", arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun saveFolder(name: String, ids: List<String>) {
        val n = name.trim()
        if (n.isEmpty() || ids.isEmpty()) return
        folders.removeAll { it.name.equals(n, true) }
        folders.add(ChatFolder(UUID.randomUUID().toString().take(8), n, ids))
        persistFolders()
    }

    fun deleteFolder(id: String) {
        folders.removeAll { it.id == id }
        persistFolders()
    }

    private fun loadQuickReplies() {
        try {
            val arr = ja(prefs.getString("quick_replies", "[]"))
            val list = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val t = arr.optString(i, "")
                if (t.isNotBlank()) list.add(t)
            }
            quickReplies.clear()
            quickReplies.addAll(list)
        } catch (_: Exception) {
        }
    }

    private fun persistQuickReplies() {
        try {
            prefs.edit().putString("quick_replies", JSONArray(quickReplies.toList()).toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun saveQuickReply(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (!quickReplies.contains(t)) quickReplies.add(t)
        persistQuickReplies()
    }

    fun deleteQuickReply(text: String) {
        quickReplies.remove(text)
        persistQuickReplies()
    }

    private fun loadNicknames() {
        nicknames.clear()
        val raw = prefs.getString("nicknames", null) ?: return
        try {
            val o = JSONObject(raw)
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = o.optString(k, "")
                if (v.isNotBlank()) nicknames[k] = v
            }
        } catch (_: Exception) {
        }
    }

    fun setNickname(chatId: String, nick: String) {
        if (nick.isBlank()) nicknames.remove(chatId) else nicknames[chatId] = nick
        val o = JSONObject()
        for ((k, v) in nicknames) o.put(k, v)
        prefs.edit().putString("nicknames", o.toString()).apply()
    }

    // ---------- calls ----------
    private fun myCallName(): String = me?.displayName?.ifBlank { SB.username } ?: SB.username

    fun startCall(chatId: String, kind: String) {
        val chat = chats.firstOrNull { it.id == chatId } ?: return
        val cid = UUID.randomUUID().toString()
        call = CallInfo(cid, chatId, kind, true, chat.title(SB.uid), "ringing", 0L)
        realtime.sendCall(chatId, cid, kind, "offer", myCallName())
    }

    fun acceptCall() {
        val c = call ?: return
        call = c.copy(status = "connected", startedAt = System.currentTimeMillis())
        realtime.sendCall(c.chatId, c.callId, c.kind, "answer", myCallName())
    }

    fun declineCall() {
        val c = call ?: return
        realtime.sendCall(c.chatId, c.callId, c.kind, "decline", myCallName())
        call = null
    }

    fun endCall() {
        val c = call ?: return
        realtime.sendCall(c.chatId, c.callId, c.kind, "end", myCallName())
        call = null
        toast(SB.appCtx, "Call ended")
    }

    fun restoreBackup(jsonText: String, onDone: (Int, Int, String?) -> Unit) {
        scope.launch {
            var restored = 0
            var skipped = 0
            try {
                val root = JSONObject(jsonText)
                val arr = root.optJSONArray("chats") ?: JSONArray()
                withContext(Dispatchers.IO) {
                    for (i in 0 until arr.length()) {
                        val co = arr.optJSONObject(i) ?: continue
                        val cid = co.s("id")
                        val chat = chats.firstOrNull { it.id == cid } ?: continue
                        val existing = try { SB.loadMessages(chat.id) } catch (_: Exception) { emptyList() }
                        val have = HashSet<String>()
                        for (m in existing) have.add(m.body + "|" + m.createdAt)
                        val msgs = co.optJSONArray("messages") ?: continue
                        for (j in 0 until msgs.length()) {
                            val mo = msgs.optJSONObject(j) ?: continue
                            val from = mo.s("from")
                            val kind = mo.s("kind").ifBlank { "text" }
                            val body = mo.s("body")
                            val createdAt = mo.s("created_at")
                            if (from != "me" || kind != "text" || body.isBlank() || createdAt.isBlank()) { skipped++; continue }
                            if (!have.add(body + "|" + createdAt)) { skipped++; continue }
                            try {
                                SB.restoreMessage(chat.id, body, createdAt)
                                restored++
                            } catch (_: Exception) {
                                skipped++
                            }
                        }
                    }
                }
                onDone(restored, skipped, null)
            } catch (e: Exception) {
                onDone(restored, skipped, e.message ?: "Restore failed")
            }
        }
    }

    fun exportChat(chatId: String, onDone: (String?, String?) -> Unit = { _, _ -> }) {
        scope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    val chat = chats.firstOrNull { it.id == chatId } ?: throw ApiException(404, "Chat not found")
                    val sb = StringBuilder()
                    sb.append("Pulse export · ").append(chat.title(SB.uid)).append("\n")
                    sb.append("Exported ").append(nowIso()).append("\n\n")
                    for (m in openMessages.toList()) {
                        val who = if (m.senderId == SB.uid) "You" else (users[m.senderId]?.name() ?: "Someone")
                        val whenS = clock(parseTs(m.createdAt))
                        val body = when {
                            m.deletedForAll -> "This message was deleted"
                            m.kind == "image" -> "[Photo]"
                            m.kind == "voice" -> "[Voice note " + formatDur(m.mediaDurationMs) + "]"
                            m.kind == "file" -> "[File] " + (m.mediaName ?: "")
                            m.kind == "sticker" -> m.body
                            m.kind == "gif" -> "[GIF] " + m.body
                            m.kind == "poll" -> "[Poll] " + m.body
                            else -> m.body
                        }
                        sb.append("[").append(whenS).append("] ").append(who).append(": ").append(body).append("\n")
                    }
                    val safe = chat.title(SB.uid).replace("[^A-Za-z0-9_-]".toRegex(), "_").ifBlank { "chat" }.take(40)
                    val fileName = "pulse-" + safe + "-" + System.currentTimeMillis() + ".txt"
                    val text = sb.toString()
                    var saved = ""
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        try {
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Pulse")
                            }
                            val uri = SB.appCtx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            if (uri != null) {
                                SB.appCtx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                                saved = "Downloads/Pulse/" + fileName
                            }
                        } catch (_: Exception) {
                        }
                    }
                    if (saved.isEmpty()) {
                        val f = File(SB.appCtx.getExternalFilesDir(null), "exports/" + fileName)
                        f.parentFile?.mkdirs()
                        f.writeText(text)
                        saved = f.absolutePath
                    }
                    saved
                }
                onDone(path, null)
            } catch (e: Exception) {
                onDone(null, e.message ?: "Export failed")
            }
        }
    }

    fun updateChat(chatId: String, f: (Chat) -> Chat) {
        val idx = chats.indexOfFirst { it.id == chatId }
        if (idx >= 0) chats[idx] = f(chats[idx])
    }

    fun patchSettings(chatId: String, fields: JSONObject, after: () -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.patchSettings(chatId, fields) }
                refreshChatsSoon()
                after()
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Could not save")
            }
        }
    }

    fun patchChat(chatId: String, fields: JSONObject, after: () -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.patchChat(chatId, fields) }
                refreshChatsSoon()
                after()
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Could not save")
            }
        }
    }

    fun startDmAndOpen(userId: String) {
        scope.launch {
            try {
                val cid = withContext(Dispatchers.IO) { SB.startDm(userId) }
                refreshChats()
                openChat(cid)
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Could not start chat")
            }
        }
    }

    fun createGroupAndOpen(name: String, ids: List<String>) {
        scope.launch {
            try {
                val cid = withContext(Dispatchers.IO) { SB.createGroup(name, ids) }
                refreshChats()
                openChat(cid)
            } catch (e: Exception) {
                toast(SB.appCtx, e.message ?: "Could not create group")
            }
        }
    }

    fun uploadAvatar(bytes: ByteArray, mime: String, onDone: (String?) -> Unit = {}) {
        scope.launch {
            try {
                val path = withContext(Dispatchers.IO) { SB.uploadAvatar(bytes, mime) }
                me = me?.copy(avatarPath = path)
                refreshChatsSoon()
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Upload failed")
            }
        }
    }

    fun updateProfile(fields: JSONObject, onDone: (String?) -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { SB.updateProfile(fields) }
                me = me?.let { m ->
                    m.copy(
                        displayName = fields.optString("display_name", m.displayName),
                        bio = fields.optString("bio", m.bio),
                        privacyLastSeen = fields.optString("privacy_last_seen", m.privacyLastSeen),
                        privacyReceipts = fields.optString("privacy_receipts", m.privacyReceipts),
                        privacyAvatar = fields.optString("privacy_avatar", m.privacyAvatar),
                        notifications = fields.optBoolean("notifications", m.notifications)
                    )
                }
                onDone(null)
            } catch (e: Exception) {
                onDone(e.message ?: "Could not save")
            }
        }
    }

    fun exportBackup(onDone: (String?, String?) -> Unit) {
        scope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    val root = JSONObject()
                    root.put("exported_at", nowIso())
                    root.put("username", SB.username)
                    root.put("display_name", me?.displayName ?: SB.displayName)
                    val arr = JSONArray()
                    for (c in chats.take(30)) {
                        val co = JSONObject()
                        co.put("id", c.id)
                        co.put("kind", c.kind)
                        co.put("name", c.title(SB.uid))
                        val msgs = JSONArray()
                        val list = try {
                            SB.loadMessages(c.id)
                        } catch (_: Exception) {
                            emptyList()
                        }
                        for (m in list.takeLast(200)) {
                            val mo = JSONObject()
                            mo.put("from", if (m.senderId == SB.uid) "me" else m.senderId)
                            mo.put("kind", m.kind)
                            mo.put("body", m.body)
                            mo.put("created_at", m.createdAt)
                            msgs.put(mo)
                        }
                        co.put("messages", msgs)
                        arr.put(co)
                    }
                    root.put("chats", arr)
                    val dir = File(SB.appCtx.getExternalFilesDir(null), "backup")
                    dir.mkdirs()
                    val f = File(dir, "pulse-backup-${System.currentTimeMillis()}.json")
                    f.writeText(root.toString(2))
                    f.absolutePath
                }
                onDone(path, null)
            } catch (e: Exception) {
                onDone(null, e.message ?: "Backup failed")
            }
        }
    }

    // ---------- realtime events ----------
    fun onRealtimeConnected() {
        rtConnected = true
        scope.launch {
            refreshAll()
            loadStatuses()
        }
    }

    fun onDbEvent(payload: JSONObject) {
        val data = payload.optJSONObject("data") ?: return
        val table = data.optString("table")
        val type = data.optString("type").ifEmpty { data.optString("eventType") }
        val rec = data.optJSONObject("record") ?: data.optJSONObject("new")
        val old = data.optJSONObject("old_record") ?: data.optJSONObject("old")
        main.post {
            when (table) {
                "pulse_messages" -> {
                    if (type == "INSERT" && rec != null) {
                        val m = parseMessage(rec)
                        if (m.chatId == openChatId && openMessages.none { it.id == m.id }) {
                            openMessages.add(m)
                            if (m.senderId != SB.uid) markRead(m.chatId)
                        }
                        if (m.senderId != SB.uid) maybeNotify(m)
                        refreshChatsSoon()
                    } else if (type == "UPDATE" && rec != null) {
                        val m = parseMessage(rec)
                        if (m.chatId == openChatId) {
                            val idx = openMessages.indexOfFirst { it.id == m.id }
                            if (idx >= 0) openMessages[idx] = m.copy(reactions = openMessages[idx].reactions, starred = openMessages[idx].starred)
                        }
                        refreshChatsSoon()
                    } else if (type == "DELETE" && old != null) {
                        val mid = old.s("id")
                        if (old.s("chat_id") == openChatId) openMessages.removeAll { it.id == mid }
                        refreshChatsSoon()
                    }
                }
                "pulse_message_reactions" -> {
                    val row = if (type == "DELETE") old else rec
                    if (row != null) {
                        val mid = row.s("message_id")
                        if (mid.isNotEmpty()) {
                            val idx = openMessages.indexOfFirst { it.id == mid }
                            if (idx >= 0) {
                                val cur = openMessages[idx]
                                val list = cur.reactions.filterNot { it.userId == row.s("user_id") }.toMutableList()
                                if (type != "DELETE") list.add(Reaction(mid, row.s("user_id"), row.s("emoji")))
                                openMessages[idx] = cur.copy(reactions = list)
                            }
                        }
                    }
                }
                "pulse_chat_members", "pulse_chats", "pulse_chat_settings" -> refreshChatsSoon()
                "pulse_statuses" -> refreshStatusesSoon()
                "pulse_polls", "pulse_poll_votes" -> {
                    val cid = openChatId
                    if (cid != null) scope.launch { loadOpen(cid, true) }
                }
                "pulse_message_deletions" -> {
                    val row = if (type == "DELETE") old else rec
                    if (row != null && row.s("user_id") == SB.uid) openMessages.removeAll { it.id == row.s("message_id") }
                }
            }
        }
    }

    fun onBroadcast(payload: JSONObject) {
        val ev = payload.optString("event")
        val inner = payload.optJSONObject("payload") ?: return
        if (ev == "call" || payload.optString("type") == "call") {
            val from = inner.s("from")
            if (from.isNotEmpty() && from != SB.uid) {
                val cid = inner.s("chat_id")
                val callId = inner.s("call_id")
                val kind = inner.s("kind").ifBlank { "voice" }
                val action = inner.s("action")
                main.post {
                    val cur = call
                    when (action) {
                        "offer" -> if (cur == null && callId.isNotEmpty()) {
                            val chat = chats.firstOrNull { it.id == cid }
                            val peer = chat?.title(SB.uid) ?: inner.s("name").ifBlank { "Someone" }
                            call = CallInfo(callId, cid, kind, false, peer, "incoming", 0L)
                        }
                        "answer" -> if (cur != null && cur.callId == callId && cur.outgoing) call = cur.copy(status = "connected", startedAt = System.currentTimeMillis())
                        "decline" -> if (cur != null && cur.callId == callId) { call = null; toast(SB.appCtx, "Call declined") }
                        "end" -> if (cur != null && cur.callId == callId) { call = null; toast(SB.appCtx, "Call ended") }
                    }
                }
            }
            return
        }
        if (ev == "typing" || payload.optString("type") == "typing") {
            val cid = inner.s("chat_id")
            val uid = inner.s("user_id")
            if (cid.isNotEmpty() && uid != SB.uid) {
                main.post { typing[cid] = TypingInfo(inner.s("name"), System.currentTimeMillis()) }
            }
        }
    }

    fun onPresence(state: JSONObject?, diff: JSONObject?) {
        main.post {
            if (state != null) {
                online.clear()
                val keys = state.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != "metas" && k.length > 8) online[k] = true
                }
            }
            if (diff != null) {
                diff.optJSONObject("joins")?.let { j ->
                    val keys = j.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k.length > 8) online[k] = true
                    }
                }
                diff.optJSONObject("leaves")?.let { l ->
                    val keys = l.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k.length > 8) online.remove(k) ?: run { online[k] = false }
                    }
                }
            }
        }
    }

    private fun maybeNotify(m: Message) {
        if (m.senderId == SB.uid) return
        if (me?.notifications == false) return
        val chat = chats.firstOrNull { it.id == m.chatId } ?: return
        if (chat.muted) return
        if (openChatId == m.chatId) return
        if (chat.locked && unlocked[chat.id] != true) return
        val sender = users[m.senderId]?.name() ?: "New message"
        val mentioned = m.kind == "text" && mentionsMe(m.body)
        val preview = when {
            m.deletedForAll -> "This message was deleted"
            m.kind == "image" -> "Photo"
            m.kind == "voice" -> "Voice note"
            m.kind == "file" -> m.mediaName ?: "File"
            m.kind == "sticker" -> "Sticker"
            m.kind == "gif" -> "GIF"
            mentioned && chat.kind == "group" -> "You were mentioned: " + m.body
            else -> m.body
        }
        Notify.message(SB.appCtx, m.chatId, if (chat.kind == "group") chat.name + ": " + sender else sender, preview)
    }

    // ---------- lock helpers ----------
    fun unlock(pin: String): Boolean {
        if (pinHash(pin) == appPinHash) {
            locked = false
            return true
        }
        return false
    }

    fun setAppLock(pin: String?) {
        if (pin == null) prefs.edit().putBoolean("app_lock", false).remove("app_pin").apply()
        else prefs.edit().putBoolean("app_lock", true).putString("app_pin", pinHash(pin)).apply()
        locked = false
    }

    fun onAppResume() {
        checkScheduled()
        if (loggedIn && appLockOn) locked = true
    }

    fun chatPinOk(chat: Chat, pin: String): Boolean {
        val h = chat.pinHash ?: return false
        return h == pinHash(pin)
    }
}
