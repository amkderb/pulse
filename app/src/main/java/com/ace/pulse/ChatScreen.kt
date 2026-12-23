package com.ace.pulse

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

fun disappearingLabel(sec: Int): String = when (sec) {
    0 -> "Off"
    300 -> "5 minutes"
    3600 -> "1 hour"
    86400 -> "24 hours"
    604800 -> "7 days"
    else -> "$sec seconds"
}

@Composable
fun ChatScreen(chatId: String) {
    val ctx = LocalContext.current
    val chat = Store.chats.firstOrNull { it.id == chatId }
    if (chat == null) {
        LaunchedEffect(Unit) { Store.closeChat() }
        return
    }
    val myId = SB.uid
    val other = chat.other(myId)
    val isGroup = chat.kind == "group"
    val listState = rememberLazyListState()
    val jumpScope = rememberCoroutineScope()
    val atEnd by remember { derivedStateOf { !listState.canScrollForward } }

    var input by remember(chatId) { mutableStateOf(Store.drafts[chatId] ?: "") }
    var replying by remember { mutableStateOf<Message?>(null) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var attachOpen by remember { mutableStateOf(false) }
    var stickerOpen by remember { mutableStateOf(false) }
    var gifOpen by remember { mutableStateOf(false) }
    var forwardFor by remember { mutableStateOf<Message?>(null) }
    var editFor by remember { mutableStateOf<Message?>(null) }
    var deleteFor by remember { mutableStateOf<Message?>(null) }
    var wallpaperOpen by remember { mutableStateOf(false) }
    var disappearOpen by remember { mutableStateOf(false) }
    var lockOpen by remember { mutableStateOf(false) }
    var removeLockOpen by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }
    var blockConfirm by remember { mutableStateOf(false) }
    var clearOpen by remember { mutableStateOf(false) }
    var leaveOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var pollOpen by remember { mutableStateOf(false) }
    var laterOpen by remember { mutableStateOf(false) }
    var stickerPack by remember { mutableStateOf(0) }
    var infoFor by remember { mutableStateOf<Message?>(null) }
    var remindFor by remember { mutableStateOf<Message?>(null) }
    var searchQ by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf("all") }
    var imgOpen by remember { mutableStateOf<String?>(null) }
    var lastTyping by remember { mutableStateOf(0L) }
    var nowTick by remember { mutableStateOf(System.currentTimeMillis()) }
    var quickOpen by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var callMenuOpen by remember { mutableStateOf(false) }
    var contactOpen by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }

    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    var recStart by remember { mutableStateOf(0L) }
    var recMs by remember { mutableStateOf(0) }
    val wave = remember { mutableStateListOf<Int>() }
    var recJob by remember { mutableStateOf<Job?>(null) }
    var gifQ by remember { mutableStateOf("") }
    var gifs by remember { mutableStateOf(listOf<String>()) }

    LaunchedEffect(Unit) {
        if (Store.openChatId != chatId) Store.openChat(chatId)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            nowTick = System.currentTimeMillis()
        }
    }
    LaunchedEffect(Store.openMessages.size) {
        if (Store.openMessages.isNotEmpty()) {
            try {
                listState.animateScrollToItem(Store.openMessages.size - 1)
            } catch (_: Exception) {
            }
        }
    }

    val startRec: () -> Unit = {
        try {
            val f = File(ctx.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val r = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(64000)
                setOutputFile(f.absolutePath)
                prepare()
                start()
            }
            recorder = r
            recFile = f
            recStart = System.currentTimeMillis()
            recMs = 0
            wave.clear()
            recording = true
            recJob = Store.scope.launch {
                while (recording) {
                    delay(120)
                    try {
                        val a = r.maxAmplitude
                        wave.add(((a / 32767f) * 9).toInt().coerceIn(1, 9))
                    } catch (_: Exception) {
                    }
                    recMs = (System.currentTimeMillis() - recStart).toInt()
                }
            }
        } catch (e: Exception) {
            recording = false
            toast(ctx, "Could not start recording")
        }
    }
    val stopRec: (Boolean) -> Unit = { send ->
        val r = recorder
        recorder = null
        recording = false
        recJob?.cancel()
        recJob = null
        try {
            r?.stop()
        } catch (_: Exception) {
        }
        try {
            r?.release()
        } catch (_: Exception) {
        }
        val f = recFile
        val dur = (System.currentTimeMillis() - recStart).toInt()
        if (send && f != null && f.exists() && dur > 500) {
            try {
                val bytes = f.readBytes()
                val rid = replying?.id
                replying = null
                Store.sendMedia(chatId, "voice", bytes, "audio/mp4", "voice.m4a", durMs = dur, waveform = wave.take(60).joinToString(","), replyTo = rid) { err ->
                    if (err != null) toast(ctx, err ?: "Not sent")
                }
            } catch (e: Exception) {
                toast(ctx, "Could not send voice note")
            }
        }
        try {
            f?.delete()
        } catch (_: Exception) {
        }
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRec() else toast(ctx, "Microphone permission is needed for voice notes")
    }
    val sendText: () -> Unit = {
        val text = input.trim()
        if (text.isNotEmpty()) {
            input = ""
            Store.drafts[chatId] = ""
            val rid = replying?.id
            replying = null
            Store.send(chatId, "text", text, replyTo = rid) { err ->
                if (err != null) toast(ctx, err ?: "Not sent")
            }
        }
    }
    val sendUri: (Uri, Boolean) -> Unit = { uri, asImage ->
        Store.scope.launch {
            try {
                val triple = withContext(Dispatchers.IO) {
                    val cr = ctx.contentResolver
                    val b = cr.openInputStream(uri)?.use { it.readBytes() } ?: throw ApiException(400, "Could not read the file")
                    var nm = "file"
                    cr.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) nm = c.getString(idx) ?: "file"
                    }
                    val mt = cr.getType(uri) ?: if (asImage) "image/jpeg" else "application/octet-stream"
                    Triple(b, nm, mt)
                }
                if (triple.first.size > 25 * 1024 * 1024) {
                    toast(ctx, "File is bigger than 25 MB")
                    return@launch
                }
                val rid = replying?.id
                replying = null
                Store.sendMedia(chatId, if (asImage) "image" else "file", triple.first, triple.third, triple.second, replyTo = rid) { err ->
                    if (err != null) toast(ctx, err ?: "Not sent")
                }
            } catch (e: Exception) {
                toast(ctx, e.message ?: "Could not send file")
            }
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        Store.pickingFile = false
        if (uri != null) sendUri(uri, true)
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        Store.pickingFile = false
        if (uri != null) sendUri(uri, false)
    }

    BackHandler { Store.closeChat() }

    val typ = Store.typing[chatId]
    val typing = typ != null && nowTick - typ.at < 5000
    val subtitle = when {
        typing -> "typing..."
        isGroup -> "${chat.members.size} members"
        other != null && Store.online[other.id] == true -> "online"
        other?.lastSeen != null -> "last seen " + ago(parseTs(other.lastSeen))
        else -> ""
    }
    val byId = Store.openMessages.associateBy { it.id }
    val searchActive = searchOpen && (searchQ.isNotBlank() || searchFilter != "all")
    val msgs = if (searchActive) Store.openMessages.filter { m ->
        (searchQ.isBlank() || m.body.contains(searchQ, true) || (m.mediaName ?: "").contains(searchQ, true)) &&
            when (searchFilter) {
                "text" -> m.kind == "text" || m.kind == "poll"
                "media" -> m.kind == "image" || m.kind == "voice" || m.kind == "file" || m.kind == "sticker" || m.kind == "gif"
                "links" -> m.body.contains("http://", true) || m.body.contains("https://", true) || m.body.contains("www.", true)
                else -> true
            }
    } else Store.openMessages

    Column(Modifier.fillMaxSize().background(C.Bg).navigationBarsPadding().imePadding()) {
        if (selecting) {
            Row(Modifier.fillMaxWidth().background(C.Card2).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("✕", fontSize = 18.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { selecting = false; picked.clear() }.padding(horizontal = 10.dp, vertical = 4.dp))
                Text("" + picked.size + " selected", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("SELECT ALL", color = C.Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    picked.clear()
                    picked.addAll(msgs.map { it.id })
                }.padding(horizontal = 4.dp, vertical = 4.dp))
                Text("COPY", color = C.Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    val txt = Store.openMessages.filter { it.id in picked }.joinToString("\n") { if (it.deletedForAll) "" else replyLabel(it) }.trim()
                    if (txt.isNotEmpty()) {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("messages", txt))
                        toast(ctx, "Copied " + picked.size + " messages")
                    }
                    selecting = false
                    picked.clear()
                }.padding(horizontal = 6.dp, vertical = 4.dp))
                Text("STAR", color = C.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    val list = Store.openMessages.filter { it.id in picked }
                    for (m in list) if (!m.starred) Store.star(chatId, m)
                    toast(ctx, "Starred " + list.size)
                    selecting = false
                    picked.clear()
                }.padding(horizontal = 6.dp, vertical = 4.dp))
                Text("DELETE", color = C.Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    val list = Store.openMessages.filter { it.id in picked }
                    for (m in list) Store.deleteMessage(chatId, m, false)
                    toast(ctx, "Deleted " + list.size)
                    selecting = false
                    picked.clear()
                }.padding(horizontal = 6.dp, vertical = 4.dp))
            }
        } else {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.closeChat() }.padding(horizontal = 10.dp, vertical = 4.dp))
            if (isGroup) Avatar(chat.title(myId), chat.iconPath, chat.id, 38.dp) else UserAvatar(other, chat.title(myId), other?.id ?: chat.id, 38.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(chat.title(myId), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) Text(subtitle, color = if (typing) C.Mint else C.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("🔍", fontSize = 17.sp, modifier = Modifier.clip(CircleShape).clickable { searchOpen = !searchOpen; if (!searchOpen) { searchQ = ""; searchFilter = "all" } }.padding(8.dp))
            Text("📞", fontSize = 16.sp, modifier = Modifier.clip(CircleShape).clickable { callMenuOpen = true }.padding(6.dp))
            Box {
                Text("⋮", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { menuOpen = true }.padding(horizontal = 10.dp, vertical = 4.dp))
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = C.Card) {
                    MenuItem("Chat info") { menuOpen = false; Store.nav = Nav.ChatInfo(chatId) }
                    MenuItem(if (chat.muted) "Unmute" else "Mute") {
                        menuOpen = false
                        val next = !chat.muted
                        Store.patchSettings(chatId, obj("muted" to next)) { Store.updateChat(chatId) { it.copy(muted = next) } }
                    }
                    MenuItem(if (chat.pinned) "Unpin" else "Pin") {
                        menuOpen = false
                        val next = !chat.pinned
                        Store.patchSettings(chatId, obj("pinned" to next)) { Store.updateChat(chatId) { it.copy(pinned = next) } }
                    }
                    MenuItem("Wallpaper") { menuOpen = false; wallpaperOpen = true }
                    MenuItem("Disappearing messages") { menuOpen = false; disappearOpen = true }
                    MenuItem(if (chat.locked) "Remove lock" else "Lock chat") {
                        menuOpen = false
                        if (chat.locked) removeLockOpen = true else lockOpen = true
                    }
                    MenuItem("Export chat") {
                        menuOpen = false
                        Store.exportChat(chatId) { path, err -> toast(ctx, if (err != null) err else "Saved to " + path) }
                    }
                    MenuItem("Clear chat") { menuOpen = false; clearOpen = true }
                    if (isGroup) MenuItem("Leave group") { menuOpen = false; leaveOpen = true }
                    else {
                        MenuItem("Block user") { menuOpen = false; blockConfirm = true }
                        MenuItem("Report user") { menuOpen = false; reportOpen = true }
                    }
                }
            }
        }
        }
        if (searchOpen) {
            PField(searchQ, { searchQ = it }, "Search in chat", Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)) {
                ChoiceChips(listOf("all" to "ALL", "text" to "TEXT", "media" to "MEDIA", "links" to "LINKS"), searchFilter) { f -> searchFilter = f }
            }
            if (searchActive) {
                Text(if (msgs.isEmpty()) "No matches" else "${msgs.size} match" + (if (msgs.size == 1) "" else "es"), color = C.Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
            }
        }
        if (chat.pinnedMessageId != null) {
            val pm = Store.openMessages.firstOrNull { it.id == chat.pinnedMessageId }
            Row(
                Modifier.fillMaxWidth().background(C.Bg2).clickable {
                    val idx = Store.openMessages.indexOfFirst { it.id == chat.pinnedMessageId }
                    if (idx >= 0) Store.scope.launch {
                        try {
                            listState.animateScrollToItem(idx)
                        } catch (_: Exception) {
                        }
                    }
                }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("📌", fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Pinned message" + (if (pm != null) " · " + (Store.users[pm.senderId]?.name() ?: if (pm.senderId == SB.uid) "You" else "Message") else ""),
                        color = C.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold
                    )
                    Text(if (pm != null) replyLabel(pm) else "Tap to view", color = C.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("✕", color = C.Muted, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable { Store.pinMessage(chatId, null) }.padding(6.dp))
            }
        }
        if (chat.disappearingSeconds > 0) {
            Text("⏱ Disappearing messages: ${disappearingLabel(chat.disappearingSeconds)}", color = C.Gold, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().background(C.Bg2).padding(horizontal = 14.dp, vertical = 4.dp))
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            WallpaperBg(chat.wallpaper) {
                if (Store.loadingChat && msgs.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading messages...", color = C.Muted) }
                } else if (msgs.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(if (searchActive) "No matches" else "Say hi. Messages sync live between phones.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(24.dp))
                    }
                } else {
                    val unreadStart = if (!searchActive && Store.openUnread > 0) (Store.openMessages.size - Store.openUnread).coerceAtLeast(0) else -1
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                        itemsIndexed(msgs, key = { _, m -> m.id }) { idx, m ->
                            val prev = if (idx > 0) msgs[idx - 1] else null
                            if (idx == unreadStart) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                    Text("UNREAD MESSAGES", color = C.Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.Emerald).padding(horizontal = 10.dp, vertical = 3.dp))
                                }
                            }
                            if (prev == null || dayLabel(parseTs(prev.createdAt)) != dayLabel(parseTs(m.createdAt))) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                    Text(dayLabel(parseTs(m.createdAt)), color = C.Muted, fontSize = 10.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.Card).padding(horizontal = 10.dp, vertical = 3.dp))
                                }
                            }
                            MessageRow(m, chat, isGroup, m.replyTo?.let { byId[it] }, {
                                if (selecting) {
                                    if (m.id in picked) picked.remove(m.id) else picked.add(m.id)
                                } else selected = m
                            }, { imgOpen = it }, { emoji -> Store.react(chatId, m, emoji) }, selecting, m.id in picked)
                        }
                    }
                }
            }
            if (msgs.isNotEmpty() && !atEnd) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(12.dp).size(40.dp).clip(CircleShape).background(C.Card).clickable {
                        jumpScope.launch { try { listState.animateScrollToItem(msgs.size - 1) } catch (_: Exception) {} }
                    },
                    contentAlignment = Alignment.Center
                ) { Text("↓", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
        }

        val mySched = Store.scheduled.filter { it.chatId == chatId }
        if (mySched.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(C.Bg2)) {
                for (s in mySched) {
                    Row(Modifier.fillMaxWidth().clickable { Store.cancelScheduled(s.id); toast(ctx, "Scheduled message cancelled") }.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🕒", fontSize = 13.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("Scheduled for " + clock(s.at) + " · " + s.body.replace("\n", " "), color = C.Gold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("✕", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }

        val rep = replying
        if (rep != null) {
            Row(Modifier.fillMaxWidth().background(C.Bg2).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("↩", color = C.Gold, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Replying to ${Store.users[rep.senderId]?.name() ?: if (rep.senderId == SB.uid) "yourself" else "message"}", color = C.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(replyLabel(rep), color = C.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("✕", color = C.Muted, fontSize = 15.sp, modifier = Modifier.clip(CircleShape).clickable { replying = null }.padding(8.dp))
            }
        }

        val mentionQuery: String? = if (isGroup && input.contains("@")) {
            val tail = input.substringAfterLast("@")
            if (!tail.contains(" ") && !tail.contains("\n")) tail else null
        } else null
        if (mentionQuery != null) {
            val cands = chat.members.filter { it.id != SB.uid && it.username.startsWith(mentionQuery, ignoreCase = true) }
            val showAll = "all".startsWith(mentionQuery, ignoreCase = true)
            if (cands.isNotEmpty() || showAll) {
                Row(Modifier.fillMaxWidth().background(C.Bg2).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showAll) {
                        Text(
                            "@all", color = C.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                val nv = input.substringBeforeLast("@") + "@all "
                                input = nv
                                Store.drafts[chatId] = nv
                            }.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    for (u in cands) {
                        Text(
                            "@" + u.username, color = C.Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                val nv = input.substringBeforeLast("@") + "@" + u.username + " "
                                input = nv
                                Store.drafts[chatId] = nv
                            }.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (recording) {
            Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("●", color = C.Danger, fontSize = 18.sp)
                Spacer(Modifier.width(8.dp))
                Text("Recording ${formatDur(recMs)}", color = C.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                PButton("CANCEL", { stopRec(false) }, color = C.Card2, textColor = C.Muted)
                Spacer(Modifier.width(8.dp))
                PButton("SEND", { stopRec(true) })
            }
        } else {
            Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                Text("＋", fontSize = 24.sp, color = C.Mint, modifier = Modifier.clip(CircleShape).clickable { attachOpen = true }.padding(8.dp))
                PField(input, { nv ->
                    input = nv
                    Store.drafts[chatId] = nv
                    val now = System.currentTimeMillis()
                    if (nv.isNotEmpty() && now - lastTyping > 2200) {
                        lastTyping = now
                        Store.realtime.sendTyping(chatId)
                    }
                }, "Message", Modifier.weight(1f), singleLine = false)
                Spacer(Modifier.width(6.dp))
                if (input.isBlank()) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(C.Card2).clickable {
                            val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (ok) startRec() else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("🎙", fontSize = 19.sp) }
                } else {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(C.Emerald).clickable { sendText() }, contentAlignment = Alignment.Center) {
                        Text("➤", color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    val sel = selected
    if (sel != null) {
        BottomSheet(onDismiss = { selected = null }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (e in listOf("👍", "❤️", "😂", "😮", "😢", "🔥", "🙏", "💯")) {
                    Text(e, fontSize = 24.sp, modifier = Modifier.clip(CircleShape).clickable { Store.react(chatId, sel, e); selected = null }.padding(5.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            MenuRow("Reply", "↩") { replying = sel; selected = null }
            if (sel.kind == "text" && !sel.deletedForAll) {
                MenuRow("Copy text", "📋") {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("message", sel.body))
                    toast(ctx, "Copied")
                    selected = null
                }
            }
            MenuRow("Forward", "➡") { forwardFor = sel; selected = null }
            MenuRow(if (sel.starred) "Remove star" else "Star", "★") { Store.star(chatId, sel); selected = null }
            val isPinned = chat.pinnedMessageId == sel.id
            MenuRow(if (isPinned) "Unpin message" else "Pin message", "📌") { Store.pinMessage(chatId, if (isPinned) null else sel.id); selected = null }
            if (!sel.deletedForAll) {
                MenuRow("Message info", "ℹ") { infoFor = sel; selected = null }
            }
            MenuRow("Remind me", "⏰") { remindFor = sel; selected = null }
            MenuRow("Select messages", "☑") { selecting = true; picked.clear(); picked.add(sel.id); selected = null }
            if (sel.senderId == SB.uid && sel.kind == "text" && !sel.deletedForAll) {
                MenuRow("Edit", "✏") { editFor = sel; selected = null }
            }
            MenuRow("Delete", "🗑", color = C.Danger) { deleteFor = sel; selected = null }
        }
    }

    if (callMenuOpen) {
        AlertDialog(
            onDismissRequest = { callMenuOpen = false },
            containerColor = C.Card,
            title = { Text("START A CALL", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    Text("Ring " + chat.title(myId) + " on Pulse. Calls connect live on the realtime link.", color = C.Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    MenuRow("VOICE CALL", "📞") { callMenuOpen = false; Store.startCall(chatId, "voice") }
                    MenuRow("VIDEO CALL", "🎥") { callMenuOpen = false; Store.startCall(chatId, "video") }
                }
            },
            confirmButton = { TextButton(onClick = { callMenuOpen = false }) { Text("CANCEL", color = C.Muted) } }
        )
    }

    if (attachOpen) {
        BottomSheet(title = "ATTACH", onDismiss = { attachOpen = false }) {
            MenuRow("Photo", "🖼") { attachOpen = false; Store.pickingFile = true; pickImage.launch("image/*") }
            MenuRow("File / document", "📄") { attachOpen = false; Store.pickingFile = true; pickFile.launch("*/*") }
            MenuRow("Sticker", "⭐") { attachOpen = false; stickerOpen = true }
            MenuRow("GIF", "🎞") { attachOpen = false; gifOpen = true }
            MenuRow("Poll", "📊") { attachOpen = false; pollOpen = true }
            MenuRow("Quick reply", "⚡") { attachOpen = false; quickOpen = true }
            MenuRow("Send later", "🕒") { attachOpen = false; laterOpen = true }
            MenuRow("Share contact", "👤") { attachOpen = false; contactOpen = true }
        }
    }

    if (contactOpen) {
        val contacts = Store.chats.flatMap { it.members }.filter { it.id != SB.uid }.distinctBy { it.id }
        BottomSheet(title = "SHARE CONTACT", onDismiss = { contactOpen = false }) {
            if (contacts.isEmpty()) {
                Text("No contacts yet. Start a chat with someone first.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            } else {
                for (c in contacts) {
                    MenuRow(c.name() + " (@" + c.username + ")", "👤") {
                        contactOpen = false
                        Store.send(chatId, "contact", c.username) { err ->
                            if (err != null) toast(ctx, err ?: "Not sent") else toast(ctx, "Contact shared")
                        }
                    }
                }
            }
        }
    }

    if (quickOpen) {
        BottomSheet(title = "QUICK REPLIES", onDismiss = { quickOpen = false }) {
            if (Store.quickReplies.isEmpty()) {
                Text("No quick replies yet. Add one in Settings, then pick Quick reply.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
            } else {
                for (r in Store.quickReplies.toList()) {
                    MenuRow(r, "⚡") {
                        val nv = if (input.isBlank()) r else input + " " + r
                        input = nv
                        Store.drafts[chatId] = nv
                        quickOpen = false
                    }
                }
            }
        }
    }

    if (laterOpen) {
        val presets = listOf(
            "In 1 minute" to (System.currentTimeMillis() + 60_000L),
            "In 10 minutes" to (System.currentTimeMillis() + 600_000L),
            "In 1 hour" to (System.currentTimeMillis() + 3_600_000L),
            "Tomorrow 9:00" to run {
                val cal = java.util.Calendar.getInstance()
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                cal.set(java.util.Calendar.HOUR_OF_DAY, 9)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
        )
        AlertDialog(
            onDismissRequest = { laterOpen = false },
            containerColor = C.Card,
            title = { Text("Send later", color = C.Text, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    PField(input, { nv -> input = nv; Store.drafts[chatId] = nv }, "Message", Modifier.fillMaxWidth(), singleLine = false)
                    Spacer(Modifier.height(8.dp))
                    for ((label, at) in presets) {
                        MenuRow(label, "🕒") {
                            val text = input.trim()
                            if (text.isEmpty()) {
                                toast(ctx, "Type a message first")
                            } else {
                                Store.scheduleMessage(chatId, text, at, replying?.id)
                                input = ""
                                Store.drafts[chatId] = ""
                                replying = null
                                laterOpen = false
                                toast(ctx, "Scheduled for " + clock(at))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { laterOpen = false }) { Text("CLOSE", color = C.Muted) } }
        )
    }

    val rem = remindFor
    if (rem != null) {
        val rpresets = listOf(
            "In 1 minute" to (System.currentTimeMillis() + 60_000L),
            "In 1 hour" to (System.currentTimeMillis() + 3_600_000L),
            "Tomorrow 9:00" to run {
                val cal = java.util.Calendar.getInstance()
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                cal.set(java.util.Calendar.HOUR_OF_DAY, 9)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
        )
        AlertDialog(
            onDismissRequest = { remindFor = null },
            containerColor = C.Card,
            title = { Text("Remind me", color = C.Text, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(rem.body.ifBlank { "[message]" }.take(120), color = C.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    for ((label, at) in rpresets) {
                        MenuRow(label, "⏰") {
                            Store.addReminder(chatId, chat.title(SB.uid), rem.body, at)
                            remindFor = null
                            toast(ctx, "Reminder set for " + clock(at))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { remindFor = null }) { Text("CLOSE", color = C.Muted) } }
        )
    }

    if (pollOpen) {
        PollDialog(onDismiss = { pollOpen = false }, onCreate = { q, opts ->
            Store.sendPoll(chatId, q, opts) { err -> if (err != null) toast(ctx, err) }
            pollOpen = false
        })
    }

    if (stickerOpen) {
        val packs = listOf(
            "REACTIONS" to listOf("😂", "❤️", "🔥", "👍", "😎", "🥳", "😭", "🤯", "😍", "🤔", "🙏", "💯", "✨", "🎉", "😅", "😴", "🤝", "👀", "💀", "🤩", "😇", "😡", "🥶", "🫡"),
            "PARTY" to listOf("🎊", "🎉", "🥂", "🍾", "🎈", "🎂", "🪩", "🎁", "🎆", "🎇", "✨", "🌟", "🥳", "😆", "💃", "🕺", "🎵", "🎤", "🍭", "🎪", "🪅", "🎯", "🏆", "👑"),
            "MOOD" to listOf("😤", "😴", "🤤", "🥱", "😬", "🫠", "🫡", "🤨", "🧐", "😏", "😌", "😔", "😞", "😢", "😭", "😱", "😨", "😰", "🤗", "🤭", "🫢", "🤫", "🤐", "😶"),
            "SPORT" to listOf("⚽", "🏀", "🎾", "🏓", "🏸", "🥅", "🏆", "🥇", "🥈", "🥉", "🎯", "🎮", "🕹", "🎲", "🎳", "🏹", "🚴", "🏊", "🏃", "🤸", "🥊", "⛹", "🏐", "🏈"),
            "FOOD" to listOf("🍕", "🍔", "🌮", "🍟", "🍗", "🥙", "🌯", "🍣", "🍜", "🍝", "🍚", "🍫", "🍩", "🍪", "🍰", "🧁", "🍦", "☕", "🥤", "🧋", "🍵", "🍉", "🍓", "🥭")
        )
        val packIdx = stickerPack.coerceIn(0, packs.size - 1)
        BottomSheet(title = "STICKERS", onDismiss = { stickerOpen = false }) {
            Column {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((pi, pk) in packs.withIndex()) {
                        Text(
                            pk.first, color = if (pi == packIdx) C.Ink else C.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (pi == packIdx) C.Emerald else C.Card2).clickable { stickerPack = pi }.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
                packs[packIdx].second.chunked(6).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (s in row) {
                            Text(s, fontSize = 30.sp, modifier = Modifier.clip(CircleShape).clickable {
                                stickerOpen = false
                                Store.send(chatId, "sticker", s, replyTo = replying?.id)
                                replying = null
                            }.padding(6.dp))
                        }
                    }
                }
            }
        }
    }

    if (gifOpen) {
        LaunchedEffect(gifQ) {
            if (gifQ.isNotBlank()) {
                delay(450)
                try {
                    val body = withContext(Dispatchers.IO) {
                        val url = "https://g.tenor.com/v1/search?q=" + URLEncoder.encode(gifQ, "UTF-8") + "&key=LIVDSRZULELA&limit=18&media_filter=tinygif"
                        SB.http.newCall(Request.Builder().url(url).build()).execute().use { r -> r.body?.string() ?: "" }
                    }
                    val list = mutableListOf<String>()
                    val results = jo(body)?.optJSONArray("results")
                    if (results != null) {
                        for (i in 0 until results.length()) {
                            val m = results.optJSONObject(i)?.optJSONArray("media")?.optJSONObject(0)
                            val u = m?.optJSONObject("tinygif")?.s("url") ?: m?.optJSONObject("gif")?.s("url")
                            if (!u.isNullOrBlank()) list.add(u)
                        }
                    }
                    gifs = list
                } catch (_: Exception) {
                    gifs = emptyList()
                }
            }
        }
        BottomSheet(title = "GIFS", onDismiss = { gifOpen = false }) {
            Column {
                PField(gifQ, { gifQ = it }, "Search GIFs", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    gifs.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (u in row) {
                                AsyncImage(model = u, contentDescription = "GIF", contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).height(110.dp).clip(RoundedCornerShape(10.dp)).clickable {
                                    gifOpen = false
                                    Store.send(chatId, "gif", u, replyTo = replying?.id)
                                    replying = null
                                })
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (gifs.isEmpty()) Text(if (gifQ.isBlank()) "Type to search GIFs" else "No GIFs found", color = C.Muted, fontSize = 12.sp)
                }
            }
        }
    }

    if (wallpaperOpen) {
        BottomSheet(title = "WALLPAPER", onDismiss = { wallpaperOpen = false }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (w in WALLPAPERS) {
                    val on = chat.wallpaper == w
                    Box(
                        Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.Emerald else C.Card2).clickable {
                            Store.patchSettings(chatId, obj("wallpaper" to w)) { Store.updateChat(chatId) { it.copy(wallpaper = w) } }
                            wallpaperOpen = false
                        },
                        contentAlignment = Alignment.Center
                    ) { Text(w, color = if (on) C.Ink else C.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }

    if (disappearOpen) {
        BottomSheet(title = "DISAPPEARING MESSAGES", onDismiss = { disappearOpen = false }) {
            for ((sec, label) in listOf(0 to "Off", 300 to "5 minutes", 3600 to "1 hour", 86400 to "24 hours", 604800 to "7 days")) {
                MenuRow(label + (if (chat.disappearingSeconds == sec) "  ✓" else ""), "⏱", color = if (chat.disappearingSeconds == sec) C.Emerald else C.Text) {
                    Store.patchChat(chatId, obj("disappearing_seconds" to sec)) { Store.refreshChatsSoon() }
                    disappearOpen = false
                }
            }
        }
    }

    if (forwardFor != null) {
        ForwardDialog(forwardFor) { forwardFor = null }
    }

    val inf = infoFor
    if (inf != null) {
        MessageInfoDialog(inf, chat) { infoFor = null }
    }

    val ed = editFor
    if (ed != null) {
        var editText by remember(ed.id) { mutableStateOf(ed.body) }
        AlertDialog(
            onDismissRequest = { editFor = null },
            containerColor = C.Card,
            title = { Text("Edit message", color = C.Text, fontWeight = FontWeight.Bold) },
            text = { PField(editText, { editText = it }, "Message", Modifier.fillMaxWidth(), singleLine = false) },
            confirmButton = { TextButton(onClick = { if (editText.isNotBlank()) { Store.editMessage(chatId, ed.id, editText.trim()); editFor = null } }) { Text("SAVE", color = C.Emerald, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { editFor = null }) { Text("CANCEL", color = C.Muted) } }
        )
    }

    val del = deleteFor
    if (del != null) {
        val mine = del.senderId == SB.uid
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            containerColor = C.Card,
            title = { Text("Delete message?", color = C.Text, fontWeight = FontWeight.Bold) },
            text = { Text(if (mine) "Delete it for everyone, or just hide it for you?" else "Hide this message for you?", color = C.Muted) },
            confirmButton = {
                Column {
                    if (mine) TextButton(onClick = { Store.deleteMessage(chatId, del, true); deleteFor = null }) { Text("DELETE FOR EVERYONE", color = C.Danger, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { Store.deleteMessage(chatId, del, false); deleteFor = null }) { Text("DELETE FOR ME", color = C.Danger, fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("CANCEL", color = C.Muted) } }
        )
    }

    if (clearOpen) {
        ConfirmDialog("Clear chat?", "Messages will be hidden from your side only.", "CLEAR", onConfirm = {
            Store.patchSettings(chatId, obj("cleared_before" to nowIso()))
            Store.openMessages.clear()
        }, onDismiss = { clearOpen = false })
    }
    if (leaveOpen) {
        ConfirmDialog("Leave group?", "You will stop receiving messages from this group.", "LEAVE", onConfirm = {
            val uid = SB.uid
            if (uid != null) {
                Store.scope.launch {
                    try {
                        withContext(Dispatchers.IO) { SB.removeMember(chatId, uid) }
                    } catch (_: Exception) {
                    }
                    Store.closeChat()
                }
            }
        }, onDismiss = { leaveOpen = false })
    }
    if (lockOpen) {
        SetPinDialog("Lock chat", "Choose a 4-6 digit PIN. The chat moves into the Locked section.", onDismiss = { lockOpen = false }, onOk = { pin ->
            val h = pinHash(pin)
            Store.patchSettings(chatId, obj("locked" to true, "lock_pin" to h)) { Store.updateChat(chatId) { it.copy(locked = true, pinHash = h) } }
            true
        })
    }
    if (removeLockOpen) {
        PinDialog("Remove chat lock", "Enter the chat PIN to unlock it.", "REMOVE", onDismiss = { removeLockOpen = false }, onOk = { pin ->
            if (Store.chatPinOk(chat, pin)) {
                Store.patchSettings(chatId, obj("locked" to false, "lock_pin" to null)) { Store.updateChat(chatId) { it.copy(locked = false, pinHash = null) } }
                Store.unlocked[chatId] = true
                true
            } else false
        })
    }
    if (blockConfirm) {
        val uid = other?.id
        ConfirmDialog("Block this user?", "They will not be able to message you and you will not see their status.", "BLOCK", onConfirm = {
            if (uid != null) {
                Store.scope.launch {
                    try {
                        withContext(Dispatchers.IO) { SB.block(uid) }
                        toast(ctx, "Blocked")
                    } catch (e: Exception) {
                        toast(ctx, e.message ?: "Could not block")
                    }
                }
            }
        }, onDismiss = { blockConfirm = false })
    }
    if (reportOpen) {
        val uid = other?.id
        ReportDialog(onDismiss = { reportOpen = false }, onSubmit = { reason ->
            reportOpen = false
            if (uid != null) {
                Store.scope.launch {
                    try {
                        withContext(Dispatchers.IO) { SB.report(uid, reason) }
                        toast(ctx, "Reported")
                    } catch (e: Exception) {
                        toast(ctx, e.message ?: "Could not report")
                    }
                }
            }
        })
    }
    val io = imgOpen
    if (io != null) {
        Dialog(onDismissRequest = { imgOpen = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { imgOpen = null }, contentAlignment = Alignment.Center) {
                AsyncImage(model = SB.mediaUrl(io), contentDescription = "Photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = C.Text, fontSize = 14.sp) },
        onClick = onClick
    )
}

@Composable
private fun ForwardDialog(msg: Message?, onDismiss: () -> Unit) {
    if (msg == null) return
    val picked = remember { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text("Forward to", color = C.Text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text("Pick one or more chats", color = C.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                for (c in Store.chats) {
                    val sel = c.id in picked
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                            if (sel) picked.remove(c.id) else picked.add(c.id)
                        }.padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (sel) "☑" else "☐", color = if (sel) C.Emerald else C.Muted, fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        if (c.kind == "group") Avatar(c.title(SB.uid), c.iconPath, c.id, 36.dp) else UserAvatar(c.other(SB.uid), c.title(SB.uid), c.id, 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(c.title(SB.uid), color = C.Text, fontSize = 14.sp)
                    }
                }
                if (Store.chats.isEmpty()) Text("No chats to forward to", color = C.Muted, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (picked.isNotEmpty()) {
                    val n = picked.size
                    for (id in picked.toList()) Store.forward(msg.id, id)
                    toast(SB.appCtx, "Forwarded to $n " + (if (n == 1) "chat" else "chats"))
                    onDismiss()
                }
            }) { Text("FORWARD", color = C.Emerald, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}

@Composable
private fun ReportDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text("Report user", color = C.Text, fontWeight = FontWeight.Bold) },
        text = { PField(reason, { reason = it }, "What happened?", Modifier.fillMaxWidth(), singleLine = false) },
        confirmButton = { TextButton(onClick = { onSubmit(reason.ifBlank { "Reported from chat" }) }) { Text("REPORT", color = C.Danger, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}


@Composable
private fun PollDialog(onDismiss: () -> Unit, onCreate: (String, List<String>) -> Unit) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text("New poll", color = C.Text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                PField(question, { question = it }, "Question", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                for (i in options.indices) {
                    PField(options[i], { options[i] = it }, "Option ${i + 1}", Modifier.fillMaxWidth().padding(bottom = 6.dp))
                }
                if (options.size < 4) {
                    Text(
                        "＋ ADD OPTION", color = C.Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { options.add("") }.padding(8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val q = question.trim()
                val opts = options.map { it.trim() }.filter { it.isNotEmpty() }
                android.util.Log.d("Pulse", "poll confirm q=" + q + " opts=" + opts)
                if (q.isNotEmpty() && opts.size >= 2) onCreate(q, opts)
            }) { Text("CREATE POLL", color = C.Emerald, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}

@Composable
private fun MessageInfoDialog(msg: Message, chat: Chat, onDismiss: () -> Unit) {
    val sentTs = parseTs(msg.createdAt)
    val others = chat.members.filter { it.id != SB.uid }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text("Message info", color = C.Text, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("Sent · " + clock(sentTs), color = C.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                for (u in others) {
                    val seen = u.privacyReceipts != "nobody" && parseTs(u.lastReceiptAt) >= sentTs - 2500L
                    val delivered = seen || parseTs(u.lastDeliveredAt) >= sentTs - 2500L
                    val status = when {
                        seen -> "Seen · " + clock(parseTs(u.lastReceiptAt))
                        delivered -> "Delivered"
                        else -> "Not delivered yet"
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(u, "?", u.id, 30.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.name(), color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(status, color = if (seen) C.Mint else C.Muted, fontSize = 11.sp)
                        }
                    }
                }
                if (others.isEmpty()) Text("No one else is in this chat yet", color = C.Muted, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("CLOSE", color = C.Mint, fontWeight = FontWeight.Bold) } }
    )
}
