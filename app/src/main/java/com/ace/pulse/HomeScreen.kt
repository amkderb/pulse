package com.ace.pulse

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!ok && !SB.prefs.getBoolean("notif_asked", false)) {
                SB.prefs.edit().putBoolean("notif_asked", true).apply()
                try {
                    permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: Exception) {
                }
            }
        }
    }
    BackHandler(enabled = Store.tab != 0) { Store.tab = 0 }
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (Store.tab) {
                0 -> ChatsTab()
                1 -> StatusScreen()
                2 -> PeopleScreen()
                else -> SettingsScreen()
            }
        }
        BottomBar()
    }
}

@Composable
private fun BottomBar() {
    Row(Modifier.fillMaxWidth().background(C.Card).border(1.dp, C.Border).padding(vertical = 6.dp)) {
        val tabs = listOf(Triple("CHATS", "💬", 0), Triple("STATUS", "◎", 1), Triple("PEOPLE", "👥", 2), Triple("SETTINGS", "⚙", 3))
        for ((label, icon, idx) in tabs) {
            val on = Store.tab == idx
            Column(Modifier.weight(1f).clickable { Store.tab = idx }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(icon, fontSize = 18.sp, color = if (on) C.Emerald else C.Muted)
                Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = if (on) C.Emerald else C.Muted)
            }
        }
    }
}

fun timeLabel(iso: String?): String {
    val ts = parseTs(iso)
    if (ts <= 0L) return ""
    val now = System.currentTimeMillis()
    return if (now - ts < 86400000L) clock(ts) else SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(ts))
}

fun previewOf(chat: Chat): String {
    val lm = chat.lastMessage ?: return "No messages yet"
    val prefix = if (lm.senderId == SB.uid) "You: " else ""
    if (lm.deletedForAll) return "$prefix" + "This message was deleted"
    return prefix + when (lm.kind) {
        "image" -> "Photo"
        "voice" -> "Voice note"
        "file" -> lm.mediaName ?: "File"
        "sticker" -> lm.body
        "gif" -> "GIF"
        "contact" -> "👤 " + (Store.users.values.firstOrNull { it.username == lm.body }?.name() ?: lm.body)
        else -> lm.body
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatRow(chat: Chat, onClick: () -> Unit, onLongPress: () -> Unit) {
    val myId = SB.uid
    val other = chat.other(myId)
    val online = other != null && Store.online[other.id] == true
    val typ = Store.typing[chat.id]
    val isTyping = typ != null && System.currentTimeMillis() - typ.at < 5000
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongPress).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            if (chat.kind == "group") Avatar(chat.title(myId), chat.iconPath, chat.id, 50.dp)
            else UserAvatar(other, chat.title(myId), other?.id ?: chat.id, 50.dp)
            if (online) Box(Modifier.align(Alignment.BottomEnd).size(13.dp).clip(CircleShape).background(C.Bg).border(2.dp, C.Emerald, CircleShape))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title(myId), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                chat.lastMessage?.let { Text(timeLabel(it.createdAt), color = C.Dim, fontSize = 11.sp) }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val draft = Store.drafts[chat.id]
                if (isTyping) {
                    Text("typing...", color = C.Mint, fontSize = 13.sp, modifier = Modifier.weight(1f))
                } else if (!draft.isNullOrBlank()) {
                    Text("Draft: " + draft, color = C.Mint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                } else {
                    Text(previewOf(chat), color = C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                if (chat.muted) Text(" 🔇", fontSize = 11.sp)
                if (chat.unread > 0) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(C.Emerald).padding(horizontal = 7.dp, vertical = 2.dp)) {
                        Text("${chat.unread}", color = C.Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun LockedChatRow(chat: Chat, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(50.dp).clip(CircleShape).background(C.Card2), contentAlignment = Alignment.Center) {
            Text("🔒", fontSize = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Locked chat", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.blur(5.dp))
            Text("Tap to unlock", color = C.Muted, fontSize = 12.sp)
        }
        Text("🔒", fontSize = 15.sp)
    }
}

@Composable
fun SetPinDialog(title: String, hint: String, onDismiss: () -> Unit, onOk: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text(title, color = C.Text, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(hint, color = C.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                PField(pin, { pin = it.filter { ch -> ch.isDigit() }.take(6); err = null }, "PIN", Modifier.fillMaxWidth(), keyboardType = KeyboardType.NumberPassword, password = true)
                if (err != null) Text(err ?: "", color = C.Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (pin.length < 4) {
                    err = "Use 4 to 6 digits"
                } else if (onOk(pin)) {
                    onDismiss()
                } else {
                    err = "Could not set PIN"
                }
            }) { Text("SET PIN", color = C.Emerald, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}

@Composable
private fun ChatsTab() {
    val myId = SB.uid
    var query by remember { mutableStateOf("") }
    var chatFilter by remember { mutableStateOf("all") }
    var showSearch by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var sheetChat by remember { mutableStateOf<Chat?>(null) }
    var pinFor by remember { mutableStateOf<Chat?>(null) }
    var setPinFor by remember { mutableStateOf<Chat?>(null) }
    var clearFor by remember { mutableStateOf<Chat?>(null) }
    var broadcastOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PULSE", color = C.Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = 4.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (Store.rtConnected) C.Emerald else C.Gold))
                    Spacer(Modifier.width(6.dp))
                    Text(if (Store.rtConnected) "Live · synced" else "Connecting...", color = C.Muted, fontSize = 11.sp)
                }
            }
            Text("✓✓", fontSize = 15.sp, color = C.Muted, modifier = Modifier.clip(CircleShape).clickable {
                for (c in Store.chats) if (c.unread > 0) Store.markRead(c.id)
            }.padding(10.dp))
            Text("🔍", fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable { showSearch = !showSearch }.padding(10.dp))
            Text("📣", fontSize = 15.sp, modifier = Modifier.clip(CircleShape).clickable { broadcastOpen = true }.padding(8.dp))
            Text("＋", fontSize = 24.sp, color = C.Emerald, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).clickable { Store.tab = 2 }.padding(horizontal = 12.dp, vertical = 4.dp))
        }
        if (showSearch) {
            PField(query, { query = it }, "Search chats", Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
            ChoiceChips(listOf("all" to "ALL", "unread" to "UNREAD", "groups" to "GROUPS"), chatFilter) { f -> chatFilter = f }
        }
        if (Store.folders.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (f in Store.folders.toList()) {
                    val on = chatFilter == "folder:" + f.id
                    Text(
                        "📁 " + f.name.uppercase(),
                        color = if (on) C.Ink else C.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) C.Emerald else C.Card2).clickable { chatFilter = if (on) "all" else "folder:" + f.id }.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
        val active = Store.chats.filter { !it.archived && (!it.locked || Store.unlocked[it.id] == true) }
        val lockedList = Store.chats.filter { !it.archived && it.locked && Store.unlocked[it.id] != true }
        val archivedList = Store.chats.filter { it.archived }
        val q = query.trim().lowercase()
        var msgResults by remember { mutableStateOf(listOf<Message>()) }
        LaunchedEffect(q) {
            if (q.isEmpty()) {
                msgResults = emptyList()
                return@LaunchedEffect
            }
            delay(350)
            try {
                msgResults = withContext(Dispatchers.IO) { SB.searchMessages(q) }
            } catch (_: Exception) {
                msgResults = emptyList()
            }
        }
        val filtered = active.filter { c ->
            val byFilter = when {
                chatFilter.startsWith("folder:") -> Store.folders.firstOrNull { it.id == chatFilter.removePrefix("folder:") }?.chatIds?.contains(c.id) == true
                chatFilter == "unread" -> c.unread > 0
                chatFilter == "groups" -> c.kind == "group"
                else -> true
            }
            byFilter && (q.isEmpty() || c.title(myId).lowercase().contains(q) || (c.lastMessage?.body ?: "").lowercase().contains(q) || c.members.any { it.name().lowercase().contains(q) || it.username.lowercase().contains(q) })
        }
        val pinned = filtered.filter { it.pinned }
        val rest = filtered.filter { !it.pinned }

        if (Store.chats.isEmpty() && q.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState("No chats yet", "Find people by @username and start chatting")
                    PButton("FIND PEOPLE", { Store.tab = 2 }, Modifier.padding(horizontal = 30.dp))
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (pinned.isNotEmpty()) {
                    item { SectionTitle("PINNED") }
                    items(pinned, key = { "p-" + it.id }) { c -> ChatRow(c, { Store.openChat(c.id) }, { sheetChat = c }) }
                }
                if (rest.isNotEmpty()) {
                    if (pinned.isNotEmpty()) item { SectionTitle("ALL CHATS") }
                    items(rest, key = { it.id }) { c -> ChatRow(c, { Store.openChat(c.id) }, { sheetChat = c }) }
                }
                if (q.isEmpty() && lockedList.isNotEmpty()) {
                    item { SectionTitle("LOCKED · ${lockedList.size}") }
                    items(lockedList, key = { "l-" + it.id }) { c -> LockedChatRow(c) { pinFor = c } }
                }
                if (q.isEmpty() && archivedList.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().clickable { showArchived = !showArchived }.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("📦", fontSize = 15.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("Archived (${archivedList.size})", color = C.Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(Modifier.weight(1f))
                            Text(if (showArchived) "▲" else "▼", color = C.Dim, fontSize = 12.sp)
                        }
                    }
                    if (showArchived) {
                        items(archivedList, key = { "a-" + it.id }) { c -> ChatRow(c, { Store.openChat(c.id) }, { sheetChat = c }) }
                    }
                }
                if (filtered.isEmpty() && pinned.isEmpty() && rest.isEmpty() && (q.isNotEmpty() || chatFilter != "all")) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (q.isNotEmpty()) "No chats match \"$q\"" else if (chatFilter.startsWith("folder:")) "No chats in this folder" else if (chatFilter == "unread") "No unread chats" else "No group chats yet",
                                color = C.Muted
                            )
                        }
                    }
                }
                if (q.isNotEmpty()) {
                    item { SectionTitle("MESSAGES · " + msgResults.size) }
                    if (msgResults.isEmpty()) {
                        item {
                            Text("No messages match \"$q\"", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                        }
                    } else {
                        items(msgResults, key = { "mr-" + it.id }) { m ->
                            val mc = Store.chats.firstOrNull { it.id == m.chatId }
                            Row(Modifier.fillMaxWidth().clickable { Store.openChat(m.chatId) }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (mc != null) {
                                    if (mc.kind == "group") Avatar(mc.title(myId), mc.iconPath, mc.id, 36.dp) else UserAvatar(mc.other(myId), mc.title(myId), mc.other(myId)?.id ?: mc.id, 36.dp)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(mc?.title(myId) ?: "Chat", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        (Store.users[m.senderId]?.name() ?: if (m.senderId == SB.uid) "You" else "Message") + ": " + (if (m.deletedForAll) "This message was deleted" else m.body.ifBlank { "[" + m.kind + "]" }),
                                        color = C.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(timeLabel(m.createdAt), color = C.Dim, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    val sc = sheetChat
    if (sc != null) {
        BottomSheet(title = sc.title(myId)) {
            MenuRow(if (sc.pinned) "Unpin chat" else "Pin chat", "📌") {
                val next = !sc.pinned
                Store.patchSettings(sc.id, obj("pinned" to next)) { Store.updateChat(sc.id) { it.copy(pinned = next) } }
                sheetChat = null
            }
            MenuRow(if (sc.muted) "Unmute" else "Mute notifications", "🔕") {
                val next = !sc.muted
                Store.patchSettings(sc.id, obj("muted" to next)) { Store.updateChat(sc.id) { it.copy(muted = next) } }
                sheetChat = null
            }
            MenuRow(if (sc.archived) "Unarchive" else "Archive", "📦") {
                val next = !sc.archived
                Store.patchSettings(sc.id, obj("archived" to next)) { Store.updateChat(sc.id) { it.copy(archived = next) } }
                sheetChat = null
            }
            MenuRow(if (sc.locked) "Remove lock" else "Lock chat", "🔒") {
                val c = sc
                sheetChat = null
                if (c.locked) pinFor = c else setPinFor = c
            }
            MenuRow("Mark as read", "✓") {
                Store.markRead(sc.id)
                sheetChat = null
            }
            if (sc.unread == 0 && sc.lastMessage != null) MenuRow("Mark as unread", "🔵") {
                Store.markUnread(sc)
                sheetChat = null
            }
            MenuRow("Chat info", "ℹ") {
                sheetChat = null
                Store.nav = Nav.ChatInfo(sc.id)
            }
            MenuRow("Clear chat", "🧹", color = C.Danger) {
                clearFor = sc
                sheetChat = null
            }
        }
    }

    val pfc = pinFor
    if (pfc != null) {
        PinDialog(title = "Unlock chat", hint = "Enter the PIN for this chat", onDismiss = { pinFor = null }, onOk = { pin ->
            if (Store.chatPinOk(pfc, pin)) {
                Store.unlocked[pfc.id] = true
                true
            } else false
        })
    }
    val spc = setPinFor
    if (spc != null) {
        SetPinDialog(title = "Lock chat", hint = "Choose a 4-6 digit PIN. The chat moves into the Locked section.", onDismiss = { setPinFor = null }, onOk = { pin ->
            val h = pinHash(pin)
            Store.patchSettings(spc.id, obj("locked" to true, "lock_pin" to h)) { Store.updateChat(spc.id) { it.copy(locked = true, pinHash = h) } }
            true
        })
    }
    val cfc = clearFor
    if (cfc != null) {
        ConfirmDialog(title = "Clear chat?", body = "Messages will be hidden from your side only.", confirm = "CLEAR", onConfirm = {
            Store.patchSettings(cfc.id, obj("cleared_before" to nowIso())) { Store.updateChat(cfc.id) { it.copy(lastMessage = null, unread = 0) } }
        }, onDismiss = { clearFor = null })
    }
    if (broadcastOpen) BroadcastDialog(onDismiss = { broadcastOpen = false })
}

@Composable
fun BroadcastDialog(onDismiss: () -> Unit) {
    val myId = SB.uid
    val targets = Store.chats.filter { it.kind != "group" && (!it.locked || Store.unlocked[it.id] == true) && it.other(myId) != null }
    val picked = remember { mutableStateListOf<String>() }
    var text by remember { mutableStateOf("") }
    var listName by remember { mutableStateOf("") }
    val lists = Store.broadcastLists
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text("NEW BROADCAST", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("Pick who gets it. Each person gets a private DM.", color = C.Muted, fontSize = 12.sp)
                if (lists.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("SAVED LISTS", color = C.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    for (l in lists) {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                picked.clear()
                                picked.addAll(l.ids.filter { id -> targets.any { it.id == id } })
                            }.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("📋", fontSize = 13.sp)
                            Spacer(Modifier.width(6.dp))
                            Text(l.name, color = C.Mint, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text("USE", color = C.Emerald, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (targets.isEmpty()) Text("No DM chats yet", color = C.Muted, fontSize = 13.sp)
                for (c in targets) {
                    val sel = c.id in picked
                    Row(Modifier.fillMaxWidth().clickable { if (sel) picked.remove(c.id) else picked.add(c.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (sel) "☑" else "☐", color = if (sel) C.Emerald else C.Muted, fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(c.title(myId), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                PField(text, { text = it }, "Message", Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PField(listName, { listName = it }, "List name", Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = {
                        val n = listName.trim()
                        if (n.isEmpty() || picked.isEmpty()) {
                            toast(SB.appCtx, "Pick chats and name the list")
                        } else {
                            Store.saveBroadcastList(n, picked.toList())
                            listName = ""
                            toast(SB.appCtx, "List saved")
                        }
                    }) { Text("SAVE LIST", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val body = text.trim()
                if (body.isNotEmpty() && picked.isNotEmpty()) {
                    val n = picked.size
                    for (id in picked.toList()) Store.send(id, "text", body)
                    toast(SB.appCtx, "Broadcast sent to $n " + (if (n == 1) "chat" else "chats"))
                    onDismiss()
                }
            }) { Text("SEND BROADCAST", color = C.Emerald, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}
