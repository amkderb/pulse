package com.ace.pulse

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChatInfoScreen(chatId: String) {
    val ctx = LocalContext.current
    val chat = Store.chats.firstOrNull { it.id == chatId }
    if (chat == null) {
        LaunchedEffect(Unit) { Store.nav = Nav.Home }
        return
    }
    val myId = SB.uid
    val isGroup = chat.kind == "group"
    val other = chat.other(myId)
    var media by remember { mutableStateOf(listOf<Message>()) }
    var links by remember { mutableStateOf(listOf<Message>()) }
    var docs by remember { mutableStateOf(listOf<Message>()) }
    var viewer by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var nameEdit by remember { mutableStateOf(chat.name) }
    var descEdit by remember { mutableStateOf(chat.description) }
    var inviteCode by remember { mutableStateOf<String?>(null) }
    var inviteErr by remember { mutableStateOf<String?>(null) }
    val pickIcon = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        Store.pickingFile = false
        if (uri != null) {
            Store.scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                    }
                    if (bytes.size > 5 * 1024 * 1024) {
                        toast(ctx, "Photo must be under 5 MB")
                    } else {
                        val mime = ctx.contentResolver.getType(uri) ?: "image/jpeg"
                        Store.uploadGroupIcon(chatId, bytes, mime) { err -> toast(ctx, err ?: "Group photo updated") }
                    }
                } catch (e: Exception) {
                    toast(ctx, e.message ?: "Upload failed")
                }
            }
        }
    }

    LaunchedEffect(chatId) {
        if (isGroup && chat.isAdmin(myId)) {
            try {
                inviteCode = withContext(Dispatchers.IO) { SB.groupCode(chatId, false) }
            } catch (e: Exception) {
                inviteErr = e.message
            }
        }
        try {
            media = withContext(Dispatchers.IO) { SB.chatMedia(chatId) }
        } catch (_: Exception) {
        }
        try {
            links = withContext(Dispatchers.IO) { SB.chatLinks(chatId) }
        } catch (_: Exception) {
        }
        try {
            docs = withContext(Dispatchers.IO) { SB.chatFiles(chatId) }
        } catch (_: Exception) {
        }
        if (other != null) {
            try {
                blocked = withContext(Dispatchers.IO) { SB.usersByIds(listOf(other.id)).firstOrNull()?.blockedByMe == true }
            } catch (_: Exception) {
            }
        }
    }
    BackHandler { Store.nav = Nav.Home }

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text(if (isGroup) "GROUP INFO" else "CONTACT INFO", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (isGroup) Avatar(chat.title(myId), chat.iconPath, chat.id, 86.dp) else UserAvatar(other, chat.title(myId), other?.id ?: chat.id, 86.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text(chat.title(myId), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            if (other != null) {
                Text("@" + other.username + (if (other.bio.isNotBlank()) " · " + other.bio else ""), color = C.Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                val status = if (Store.online[other.id] == true) "online now" else if (other.lastSeen != null) "last seen " + ago(parseTs(other.lastSeen)) else ""
                if (status.isNotBlank()) Text(status, color = if (Store.online[other.id] == true) C.Emerald else C.Dim, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(top = 2.dp), textAlign = TextAlign.Center)
            } else {
                Text("${chat.members.size} members", color = C.Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                if (chat.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(chat.description, color = C.Text, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp), textAlign = TextAlign.Center)
                }
            }
            if (isGroup && chat.isAdmin(myId)) {
                Spacer(Modifier.height(12.dp))
                PButton("CHANGE GROUP PHOTO", { Store.pickingFile = true; pickIcon.launch("image/*") }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Mint)
                Spacer(Modifier.height(10.dp))
                PField(nameEdit, { nameEdit = it }, "Group name", Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                PButton("RENAME GROUP", {
                    if (nameEdit.isNotBlank()) Store.patchChat(chatId, obj("name" to nameEdit.trim())) { toast(ctx, "Group renamed") }
                }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
                Spacer(Modifier.height(10.dp))
                PField(descEdit, { descEdit = it }, "Group description", Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                PButton("SAVE DESCRIPTION", {
                    Store.patchChat(chatId, obj("description" to descEdit.trim())) { toast(ctx, "Description saved") }
                }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Bg2).padding(12.dp)) {
                    Text("INVITE CODE", color = C.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Spacer(Modifier.height(3.dp))
                    Text(inviteCode ?: (inviteErr ?: "Loading..."), color = if (inviteErr != null) C.Danger else C.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Anyone with this code can join the group from People → Join a group.", color = C.Muted, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PButton("SHARE CODE", {
                            val code = inviteCode
                            if (code != null) {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Pulse invite", "Join my Pulse group \"" + chat.title(myId) + "\" with code " + code))
                                toast(ctx, "Invite copied")
                            }
                        }, Modifier.weight(1f), color = C.Emerald, textColor = C.Ink)
                        PButton("NEW CODE", {
                            Store.scope.launch {
                                try {
                                    inviteCode = withContext(Dispatchers.IO) { SB.groupCode(chatId, true) }
                                    inviteErr = null
                                    toast(ctx, "New invite code created")
                                } catch (e: Exception) {
                                    toast(ctx, e.message ?: "Could not create a code")
                                }
                            }
                        }, Modifier.weight(1f), color = C.Card2, textColor = C.Text)
                    }
                }
            }
            if (!isGroup && other != null) {
                var nickEdit by remember(chatId) { mutableStateOf(Store.nicknames[chatId] ?: "") }
                SectionTitle("NICKNAME")
                PField(nickEdit, { nickEdit = it }, "Nickname", Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                PButton("SAVE NICKNAME", {
                    Store.setNickname(chatId, nickEdit.trim())
                    toast(ctx, if (nickEdit.isBlank()) "Nickname cleared" else "Nickname saved")
                }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Mint)
            }
            SectionTitle("MEMBERS")
            for (m in chat.members) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(m, "?", m.id, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.name() + if (m.id == myId) " (you)" else "", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (m.role == "admin") Text("  ADMIN", color = C.Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("@" + m.username, color = C.Muted, fontSize = 11.sp)
                    }
                    if (isGroup && chat.isAdmin(myId) && m.id != myId) {
                        TextButton(onClick = {
                            val next = if (m.role == "admin") "member" else "admin"
                            Store.scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { SB.setRole(chatId, m.id, next) }
                                    Store.refreshChatsSoon()
                                } catch (e: Exception) {
                                    toast(ctx, e.message ?: "Failed")
                                }
                            }
                        }) { Text(if (m.role == "admin") "DEMOTE" else "ADMIN", color = C.Mint, fontSize = 10.sp) }
                        TextButton(onClick = {
                            Store.scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { SB.removeMember(chatId, m.id) }
                                    Store.refreshChatsSoon()
                                } catch (e: Exception) {
                                    toast(ctx, e.message ?: "Failed")
                                }
                            }
                        }) { Text("REMOVE", color = C.Danger, fontSize = 10.sp) }
                    }
                }
            }
            if (isGroup) {
                if (chat.isAdmin(myId)) {
                    Spacer(Modifier.height(6.dp))
                    PButton("ADD MEMBER", { addOpen = true }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Mint)
                } else {
                    Text("Only admins can add or remove members", color = C.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            SectionTitle("MEDIA · ${media.size}")
            if (media.isEmpty()) {
                Text("No photos or GIFs shared yet", color = C.Muted, fontSize = 12.sp)
            } else {
                media.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        for (m in row) {
                            val model = if (m.kind == "gif") m.body else SB.mediaUrl(m.mediaPath ?: "")
                            AsyncImage(model = model, contentDescription = "Media", contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(8.dp)).clickable { viewer = model })
                        }
                        if (row.size < 3) Spacer(Modifier.weight(1f))
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            SectionTitle("LINKS · " + links.size)
            if (links.isEmpty()) {
                Text("No links shared yet", color = C.Muted, fontSize = 12.sp)
            } else {
                for (m in links.take(10)) {
                    Text(m.body.take(140), color = C.Mint, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp))
                }
            }
            SectionTitle("DOCUMENTS · " + docs.size)
            if (docs.isEmpty()) {
                Text("No files or voice notes yet", color = C.Muted, fontSize = 12.sp)
            } else {
                for (m in docs.take(10)) {
                    Text((m.mediaName ?: if (m.kind == "voice") "Voice note" else "File") + " · " + clock(parseTs(m.createdAt)), color = C.Text, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp))
                }
            }
            if (!isGroup && other != null) {
                SectionTitle("PRIVACY")
                PButton(if (blocked) "UNBLOCK USER" else "BLOCK USER", {
                    val next = !blocked
                    Store.scope.launch {
                        try {
                            withContext(Dispatchers.IO) { if (next) SB.block(other.id) else SB.unblock(other.id) }
                            blocked = next
                            toast(ctx, if (next) "Blocked" else "Unblocked")
                        } catch (e: Exception) {
                            toast(ctx, e.message ?: "Failed")
                        }
                    }
                }, Modifier.fillMaxWidth(), color = if (blocked) C.Card2 else C.Danger, textColor = if (blocked) C.Text else Color.White)
                Spacer(Modifier.height(8.dp))
                PButton("REPORT USER", {
                    Store.scope.launch {
                        try {
                            withContext(Dispatchers.IO) { SB.report(other.id, "Reported from chat info") }
                            toast(ctx, "Report sent to the Pulse team")
                        } catch (e: Exception) {
                            toast(ctx, e.message ?: "Failed")
                        }
                    }
                }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Muted)
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    if (addOpen) {
        AddMemberDialog(chatId, chat.members.map { it.id }.toSet()) { addOpen = false }
    }
    val v = viewer
    if (v != null) {
        Dialog(onDismissRequest = { viewer = null }) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewer = null }, contentAlignment = Alignment.Center) {
                AsyncImage(model = v, contentDescription = "Photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun AddMemberDialog(chatId: String, existing: Set<String>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<User>()) }
    LaunchedEffect(q) {
        if (q.isNotBlank()) {
            delay(300)
            try {
                results = withContext(Dispatchers.IO) { SB.searchUsers(q) }
            } catch (_: Exception) {
                results = emptyList()
            }
        } else {
            results = emptyList()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text("Add member", color = C.Text, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                PField(q, { q = it }, "Search @username", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Column(Modifier.height(220.dp).verticalScroll(rememberScrollState())) {
                    for (u in results) {
                        if (existing.contains(u.id)) continue
                        Row(Modifier.fillMaxWidth().clickable {
                            Store.scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { SB.addMember(chatId, u.id) }
                                    Store.refreshChatsSoon()
                                    toast(ctx, u.name() + " added")
                                    onDismiss()
                                } catch (e: Exception) {
                                    toast(ctx, e.message ?: "Could not add")
                                }
                            }
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            UserAvatar(u, "?", u.id, 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(u.name(), color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("@" + u.username, color = C.Muted, fontSize = 11.sp)
                            }
                        }
                    }
                    if (results.isEmpty()) Text(if (q.isBlank()) "Search for someone to add" else "No one found", color = C.Muted, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("CLOSE", color = C.Muted) } }
    )
}
