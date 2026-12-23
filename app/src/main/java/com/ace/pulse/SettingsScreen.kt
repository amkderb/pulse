package com.ace.pulse

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Card).padding(13.dp)) { content() }
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val me = Store.me
    var display by remember(me?.displayName) { mutableStateOf(me?.displayName ?: SB.displayName) }
    var bio by remember(me?.bio) { mutableStateOf(me?.bio ?: "") }
    var newPw by remember { mutableStateOf("") }
    var pinOpen by remember { mutableStateOf(false) }
    var pinOffOpen by remember { mutableStateOf(false) }
    var logoutOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var backupPath by remember { mutableStateOf<String?>(null) }
    var backupErr by remember { mutableStateOf<String?>(null) }
    var restoreMsg by remember { mutableStateOf<String?>(null) }
    var restoreErr by remember { mutableStateOf<String?>(null) }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            restoreMsg = null
            restoreErr = null
            try {
                val txt = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                Store.restoreBackup(txt) { n, skipped, err ->
                    if (err != null) restoreErr = err else restoreMsg = "Restored $n messages" + (if (skipped > 0) " · $skipped skipped" else "")
                }
            } catch (e: Exception) {
                restoreErr = e.message ?: "Could not read file"
            }
        }
    }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        Store.pickingFile = false
        if (uri != null) {
            Store.scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        val b = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                        if (b.size > 5 * 1024 * 1024) throw ApiException(400, "Photo must be under 5 MB")
                        b
                    }
                    val mime = ctx.contentResolver.getType(uri) ?: "image/jpeg"
                    Store.uploadAvatar(bytes, mime) { err -> toast(ctx, err ?: "Photo updated") }
                } catch (e: Exception) {
                    toast(ctx, e.message ?: "Upload failed")
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("SETTINGS", color = C.Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 3.sp)
        Spacer(Modifier.height(10.dp))
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(Store.users[SB.uid], display.ifBlank { "You" }, SB.uid ?: "", 62.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(display.ifBlank { "You" }, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("@" + (me?.username ?: SB.username), color = C.Muted, fontSize = 12.sp)
                }
                PButton("CHANGE PHOTO", { Store.pickingFile = true; pickAvatar.launch("image/*") }, color = C.Card2, textColor = C.Text)
            }
            Spacer(Modifier.height(10.dp))
            PField(display, { display = it }, "Display name", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            PField(bio, { bio = it }, "Bio", Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            PButton("SAVE PROFILE", {
                Store.updateProfile(obj("display_name" to display.trim(), "bio" to bio.trim())) { err -> toast(ctx, err ?: "Profile saved") }
            }, Modifier.fillMaxWidth())
        }
        SectionTitle("ACCOUNT")
        CardBox {
            PField(newPw, { newPw = it }, "New password (6+ chars)", Modifier.fillMaxWidth(), password = true)
            Spacer(Modifier.height(8.dp))
            PButton("CHANGE PASSWORD", {
                if (newPw.length < 6) {
                    toast(ctx, "Password must be at least 6 characters")
                } else {
                    Store.scope.launch {
                        try {
                            withContext(Dispatchers.IO) { SB.changePassword(newPw) }
                            newPw = ""
                            toast(ctx, "Password changed")
                        } catch (e: Exception) {
                            toast(ctx, e.message ?: "Could not change password")
                        }
                    }
                }
            }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
        }
        SectionTitle("PRIVACY")
        CardBox {
            Text("Last seen", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            ChoiceChips(listOf("everyone" to "EVERYONE", "contacts" to "CONTACTS", "nobody" to "NOBODY"), me?.privacyLastSeen ?: "everyone") { v ->
                Store.updateProfile(obj("privacy_last_seen" to v)) { err -> if (err != null) toast(ctx, err) }
            }
            Spacer(Modifier.height(12.dp))
            Text("Read receipts", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            ChoiceChips(listOf("everyone" to "EVERYONE", "contacts" to "CONTACTS", "nobody" to "NOBODY"), me?.privacyReceipts ?: "everyone") { v ->
                Store.updateProfile(obj("privacy_receipts" to v)) { err -> if (err != null) toast(ctx, err) }
            }
            Spacer(Modifier.height(12.dp))
            Text("Profile photo", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            ChoiceChips(listOf("everyone" to "EVERYONE", "contacts" to "CONTACTS", "nobody" to "NOBODY"), me?.privacyAvatar ?: "everyone") { v ->
                Store.updateProfile(obj("privacy_avatar" to v)) { err -> if (err != null) toast(ctx, err) }
            }
        }
        SectionTitle("SECURITY")
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("App passcode", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(if (Store.appLockOn) "On · asked every time you open Pulse" else "Off · lock the whole app with a PIN", color = C.Muted, fontSize = 12.sp)
                }
                PButton(if (Store.appLockOn) "TURN OFF" else "SET PASSCODE", {
                    if (Store.appLockOn) pinOffOpen = true else pinOpen = true
                }, color = if (Store.appLockOn) C.Card2 else C.Emerald, textColor = if (Store.appLockOn) C.Text else C.Ink)
            }
            Spacer(Modifier.height(8.dp))
            Text("Chat locks live inside each chat menu (⋮ → Lock chat) and hide the chat under the Locked section.", color = C.Dim, fontSize = 11.sp)
        }
        SectionTitle("CHATS")
        CardBox {
            PButton("STARRED MESSAGES", { Store.nav = Nav.Starred }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            Spacer(Modifier.height(8.dp))
            PButton("BLOCKED USERS", { Store.nav = Nav.Blocked }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            Spacer(Modifier.height(8.dp))
            PButton("REMINDERS & SCHEDULED", { Store.nav = Nav.Reminders }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            Spacer(Modifier.height(8.dp))
            PButton("CHAT FOLDERS", { Store.nav = Nav.Folders }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            Spacer(Modifier.height(8.dp))
            PButton("QUICK REPLIES", { Store.nav = Nav.QuickReplies }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            Spacer(Modifier.height(12.dp))
            Text("Text size", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            ChoiceChips(listOf("small" to "SMALL", "default" to "DEFAULT", "large" to "LARGE"), Store.textSize) { v -> Store.chooseTextSize(v) }
        }
        SectionTitle("DANGER ZONE")
        CardBox {
            Text("Delete account removes your profile, chats and messages for good.", color = C.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            PButton("DELETE ACCOUNT", { deleteOpen = true }, Modifier.fillMaxWidth(), color = C.Danger, textColor = Color.White)
        }
        SectionTitle("NOTIFICATIONS")
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Message alerts", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Live alerts while Pulse stays connected", color = C.Muted, fontSize = 12.sp)
                }
                val on = me?.notifications != false
                PButton(if (on) "ON" else "OFF", {
                    val next = !on
                    Store.updateProfile(obj("notifications" to next)) { err -> toast(ctx, err ?: if (next) "Notifications on" else "Notifications off") }
                }, color = if (on) C.Emerald else C.Card2, textColor = if (on) C.Ink else C.Muted)
            }
        }
        SectionTitle("BACKUP")
        CardBox {
            Text("Messages live in your Supabase cloud and sync to any phone you sign in on. Export a copy of your chats to a file, or restore your own messages from one.", color = C.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            PButton("EXPORT BACKUP", {
                backupPath = null
                backupErr = null
                Store.exportBackup { path, err ->
                    backupPath = path
                    backupErr = err
                }
            }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            if (backupPath != null) Text("Saved: " + backupPath, color = C.Mint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            if (backupErr != null) Text(backupErr ?: "", color = C.Danger, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(6.dp))
            PButton("RESTORE BACKUP", {
                restoreMsg = null
                restoreErr = null
                try {
                    pickBackup.launch(arrayOf("*/*"))
                } catch (e: Exception) {
                    restoreErr = e.message ?: "Could not open file picker"
                }
            }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
            if (restoreMsg != null) Text(restoreMsg ?: "", color = C.Mint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            if (restoreErr != null) Text(restoreErr ?: "", color = C.Danger, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
        SectionTitle("ABOUT")
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (Store.rtConnected) C.Emerald else C.Gold))
                Spacer(Modifier.width(7.dp))
                Text("Connected to Supabase · " + (if (Store.rtConnected) "live realtime" else "connecting..."), color = C.Text, fontSize = 13.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text("PULSE v${BuildConfig.VERSION_NAME} · build ${BuildConfig.GIT_SHA.take(7)}", color = C.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            PButton("ASK PALLY", {
                openUrl(ctx, "https://wa.me/" + SB.PALLY_NUMBER + "?text=" + Uri.encode("Hey Pally, I'm using Pulse"))
            }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Gold)
        }
        Spacer(Modifier.height(14.dp))
        PButton("LOG OUT", { logoutOpen = true }, Modifier.fillMaxWidth(), color = C.Danger, textColor = Color.White)
        Spacer(Modifier.height(30.dp))
    }

    if (pinOpen) {
        SetPinDialog("Set app passcode", "Choose a 4-6 digit PIN to lock the whole app.", onDismiss = { pinOpen = false }, onOk = { pin ->
            Store.setAppLock(pin)
            toast(ctx, "App passcode on")
            true
        })
    }
    if (pinOffOpen) {
        PinDialog("Turn off passcode", "Enter your current passcode.", "TURN OFF", onDismiss = { pinOffOpen = false }, onOk = { pin ->
            if (pinHash(pin) == Store.appPinHash) {
                Store.setAppLock(null)
                toast(ctx, "App passcode off")
                true
            } else false
        })
    }
    if (logoutOpen) {
        ConfirmDialog("Log out?", "You will need your username and password to sign back in.", "LOG OUT", onConfirm = {
            Store.onLoggedOut()
        }, onDismiss = { logoutOpen = false })
    }
    if (deleteOpen) {
        ConfirmDialog("Delete account?", "This permanently deletes your Pulse account, profile, chats and messages. It cannot be undone.", "DELETE", onConfirm = {
            Store.deleteAccount { err -> if (err != null) toast(ctx, err) }
        }, onDismiss = { deleteOpen = false })
    }
}

@Composable
fun StarredScreen() {
    BackHandler { Store.nav = Nav.Home }
    var list by remember { mutableStateOf<List<Message>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            list = withContext(Dispatchers.IO) { SB.starredMessages() }
        } catch (e: Exception) {
            list = emptyList()
            err = e.message
        }
    }
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text("STARRED MESSAGES", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        val l = list
        if (l == null) {
            Text("Loading...", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        } else if (l.isEmpty()) {
            Text(err ?: "No starred messages yet. Long-press a message and tap Star.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                for (m in l) {
                    val chat = Store.chats.firstOrNull { it.id == m.chatId }
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(C.Card).clickable {
                            Store.nav = Nav.Home
                            Store.openChat(m.chatId)
                        }.padding(12.dp)
                    ) {
                        Text(
                            (chat?.title(SB.uid) ?: "Chat") + " · " + (Store.users[m.senderId]?.name() ?: if (m.senderId == SB.uid) "You" else "Message"),
                            color = C.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(replyLabel(m), color = C.Text, fontSize = 14.sp)
                        Spacer(Modifier.height(3.dp))
                        Text(clock(parseTs(m.createdAt)), color = C.Dim, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun BlockedScreen() {
    val ctx = LocalContext.current
    BackHandler { Store.nav = Nav.Home }
    var list by remember { mutableStateOf<List<User>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        try {
            list = withContext(Dispatchers.IO) { SB.blockedUsers() }
        } catch (e: Exception) {
            list = emptyList()
            err = e.message
        }
    }
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text("BLOCKED USERS", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        val l = list
        if (l == null) {
            Text("Loading...", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        } else if (l.isEmpty()) {
            Text(err ?: "No one is blocked", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                for (u in l) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(C.Card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(u, "?", u.id, 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.name(), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("@" + u.username, color = C.Muted, fontSize = 11.sp)
                        }
                        PButton("UNBLOCK", {
                            Store.scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { SB.unblock(u.id) }
                                    toast(ctx, "Unblocked")
                                    tick += 1
                                } catch (e: Exception) {
                                    toast(ctx, e.message ?: "Failed")
                                }
                            }
                        }, color = C.Card2, textColor = C.Text)
                    }
                }
            }
        }
    }
}

@Composable
fun RemindersScreen() {
    val ctx = LocalContext.current
    BackHandler { Store.nav = Nav.Home }
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text("REMINDERS & SCHEDULED", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        val rems = Store.reminders.toList().sortedBy { it.at }
        val sched = Store.scheduled.toList().sortedBy { it.at }
        if (rems.isEmpty() && sched.isEmpty()) {
            Text("Nothing scheduled. Long-press a message and tap Remind me, or use Send later.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                if (rems.isNotEmpty()) {
                    SectionTitle("REMINDERS · ${rems.size}")
                    for (r in rems) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(C.Card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("⏰", fontSize = 16.sp, modifier = Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) {
                                Text((r.chatTitle.ifBlank { "Chat" }) + " · " + clock(r.at), color = C.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(r.text, color = C.Text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            PButton("CANCEL", {
                                Store.cancelReminder(r.id)
                                toast(ctx, "Reminder cancelled")
                            }, color = C.Card2, textColor = C.Text)
                        }
                    }
                }
                if (sched.isNotEmpty()) {
                    SectionTitle("SCHEDULED · ${sched.size}")
                    for (s in sched) {
                        val chat = Store.chats.firstOrNull { it.id == s.chatId }
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(C.Card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("🕒", fontSize = 16.sp, modifier = Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) {
                                Text((chat?.title(SB.uid) ?: "Chat") + " · " + clock(s.at), color = C.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(s.body.replace("\n", " "), color = C.Text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            PButton("CANCEL", {
                                Store.cancelScheduled(s.id)
                                toast(ctx, "Scheduled message cancelled")
                            }, color = C.Card2, textColor = C.Text)
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun FoldersScreen() {
    val ctx = LocalContext.current
    BackHandler { Store.nav = Nav.Home }
    var name by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>() }
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text("CHAT FOLDERS", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
            if (Store.folders.isEmpty()) {
                Text("No folders yet. Group chats into a folder, then pick it from the chips on Chats.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            } else {
                SectionTitle("YOUR FOLDERS · " + Store.folders.size)
                for (f in Store.folders.toList()) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(C.Card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("📁", fontSize = 16.sp, modifier = Modifier.width(28.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("" + f.chatIds.size + " " + (if (f.chatIds.size == 1) "chat" else "chats"), color = C.Muted, fontSize = 11.sp)
                        }
                        PButton("DELETE", {
                            Store.deleteFolder(f.id)
                            toast(ctx, "Folder deleted")
                        }, color = C.Card2, textColor = C.Text)
                    }
                }
            }
            SectionTitle("NEW FOLDER")
            CardBox {
                PField(name, { name = it }, "Folder name", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Pick chats for this folder", color = C.Muted, fontSize = 12.sp)
                for (c in Store.chats.filter { !it.archived }) {
                    val on = c.id in picked
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                        if (on) picked.remove(c.id) else picked.add(c.id)
                    }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (on) "☑" else "☐", color = if (on) C.Emerald else C.Muted, fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        if (c.kind == "group") Avatar(c.title(SB.uid), c.iconPath, c.id, 34.dp) else UserAvatar(c.other(SB.uid), c.title(SB.uid), c.id, 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(c.title(SB.uid), color = C.Text, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                PButton("SAVE FOLDER", {
                    if (name.trim().isEmpty()) {
                        toast(ctx, "Type a folder name")
                    } else if (picked.isEmpty()) {
                        toast(ctx, "Pick at least one chat")
                    } else {
                        Store.saveFolder(name.trim(), picked.toList())
                        name = ""
                        picked.clear()
                        toast(ctx, "Folder saved")
                    }
                }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun QuickRepliesScreen() {
    val ctx = LocalContext.current
    BackHandler { Store.nav = Nav.Home }
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text("QUICK REPLIES", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
            if (Store.quickReplies.isEmpty()) {
                Text("No quick replies yet. Save one, then send it from ＋ in any chat.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            } else {
                SectionTitle("SAVED · " + Store.quickReplies.size)
                for (r in Store.quickReplies.toList()) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(C.Card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⚡", fontSize = 16.sp, modifier = Modifier.width(28.dp))
                        Text(r, color = C.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        PButton("DELETE", {
                            Store.deleteQuickReply(r)
                            toast(ctx, "Deleted")
                        }, color = C.Card2, textColor = C.Text)
                    }
                }
            }
            SectionTitle("NEW QUICK REPLY")
            CardBox {
                PField(text, { text = it }, "Quick reply text", Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                PButton("SAVE REPLY", {
                    if (text.trim().isEmpty()) {
                        toast(ctx, "Type a reply first")
                    } else {
                        Store.saveQuickReply(text.trim())
                        text = ""
                        toast(ctx, "Quick reply saved")
                    }
                }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
