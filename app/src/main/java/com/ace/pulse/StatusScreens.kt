package com.ace.pulse

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

fun statusBg(key: String): Brush = when (key) {
    "gold" -> Brush.linearGradient(listOf(Color(0xFF5A4210), Color(0xFF1A1204)))
    "navy" -> Brush.linearGradient(listOf(Color(0xFF12304C), Color(0xFF06121F)))
    "violet" -> Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFF1A1030)))
    "rose" -> Brush.linearGradient(listOf(Color(0xFF831843), Color(0xFF2A0F1E)))
    else -> Brush.linearGradient(listOf(Color(0xFF065F46), Color(0xFF04160F)))
}

@Composable
fun StatusScreen() {
    val ctx = LocalContext.current
    var addOpen by remember { mutableStateOf(false) }
    var addKind by remember { mutableStateOf(0) }
    var addText by remember { mutableStateOf("") }
    var addBg by remember { mutableStateOf("emerald") }
    var photoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var photoMime by remember { mutableStateOf("image/jpeg") }
    var posting by remember { mutableStateOf(false) }
    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        Store.pickingFile = false
        if (uri != null) {
            Store.scope.launch {
                try {
                    val pair = withContext(Dispatchers.IO) {
                        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                        bytes to (ctx.contentResolver.getType(uri) ?: "image/jpeg")
                    }
                    if (pair.first.size > 25 * 1024 * 1024) toast(ctx, "Image too big (max 25 MB)") else {
                        photoBytes = pair.first
                        photoMime = pair.second
                    }
                } catch (_: Exception) {
                    toast(ctx, "Could not read image")
                }
            }
        }
    }
    LaunchedEffect(Unit) { Store.loadStatuses() }
    val meUser = Store.me?.let { User(it.id, it.username, it.displayName, it.bio, it.avatarPath) }
    val mine = Store.statuses.filter { it.userId == SB.uid }
    val others = Store.statuses.filter { it.userId != SB.uid }.groupBy { it.userId }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("STATUS", color = C.Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 3.sp, modifier = Modifier.weight(1f))
            Text("🔄", fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable { Store.refreshStatusesSoon() }.padding(8.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Card).clickable { addOpen = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    UserAvatar(meUser, Store.me?.displayName ?: SB.displayName, SB.uid ?: "", 52.dp)
                    Box(Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(C.Emerald), contentAlignment = Alignment.Center) {
                        Text("+", color = C.Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("My status", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(if (mine.isEmpty()) "Tap to add status update" else "${mine.size} update" + (if (mine.size > 1) "s" else "") + " · expires in 24h", color = C.Muted, fontSize = 12.sp)
                }
            }
            if (mine.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                MenuRow("View my status (${mine.size})", "👁") { Store.nav = Nav.StatusView(SB.uid ?: "") }
            }
            SectionTitle("RECENT UPDATES")
            if (others.isEmpty()) {
                Text("No status updates from people yet", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
            }
            for ((uid, list) in others) {
                val u = Store.users[uid]
                Row(Modifier.fillMaxWidth().clickable { Store.nav = Nav.StatusView(uid) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.border(2.dp, C.Emerald, CircleShape).padding(2.dp)) { UserAvatar(u, "?", uid, 48.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(u?.name() ?: "User", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${list.size} update" + (if (list.size > 1) "s" else "") + " · " + ago(parseTs(list.first().createdAt)), color = C.Muted, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (addOpen) {
        BottomSheet(title = "NEW STATUS", onDismiss = { addOpen = false }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuthTab2("TEXT", addKind == 0, Modifier.weight(1f)) { addKind = 0 }
                AuthTab2("PHOTO", addKind == 1, Modifier.weight(1f)) { addKind = 1 }
            }
            Spacer(Modifier.height(10.dp))
            if (addKind == 0) {
                PField(addText, { addText = it }, "Type your status", Modifier.fillMaxWidth(), singleLine = false)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (bg in listOf("emerald", "gold", "navy", "violet", "rose")) {
                        Box(Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(10.dp)).background(statusBg(bg)).border(if (addBg == bg) 2.dp else 1.dp, if (addBg == bg) C.Emerald else C.Border, RoundedCornerShape(10.dp)).clickable { addBg = bg })
                    }
                }
            } else {
                if (photoBytes == null) {
                    PButton("PICK PHOTO", { Store.pickingFile = true; pickImg.launch("image/*") }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Text)
                } else {
                    Text("Photo selected · ${fmtSize(photoBytes!!.size.toLong())}", color = C.Mint, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    PField(addText, { addText = it }, "Caption (optional)", Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(12.dp))
            PButton(if (posting) "POSTING..." else "POST STATUS", {
                if (posting) return@PButton
                if (addKind == 0 && addText.isBlank()) {
                    toast(ctx, "Type something first")
                    return@PButton
                }
                if (addKind == 1 && photoBytes == null) {
                    toast(ctx, "Pick a photo first")
                    return@PButton
                }
                posting = true
                Store.scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (addKind == 0) {
                                SB.postStatus("text", addText.trim(), null, addBg)
                            } else {
                                val path = "statuses/${SB.uid}/${UUID.randomUUID()}.jpg"
                                SB.upload(path, photoBytes!!, photoMime)
                                SB.postStatus("image", addText.trim(), path, addBg)
                            }
                        }
                        Store.loadStatuses()
                        posting = false
                        addOpen = false
                        addText = ""
                        photoBytes = null
                    } catch (e: Exception) {
                        posting = false
                        toast(ctx, e.message ?: "Could not post status")
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = !posting)
        }
    }
}

@Composable
fun AuthTab2(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(if (selected) C.Emerald else C.Card2).clickable { onClick() }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) C.Ink else C.Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
    }
}

@Composable
fun StatusViewerScreen(userId: String) {
    val ctx = LocalContext.current
    BackHandler { Store.nav = Nav.Home }
    val list = Store.statuses.filter { it.userId == userId }.sortedBy { parseTs(it.createdAt) }
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { Store.nav = Nav.Home }
        return
    }
    var idx by remember { mutableStateOf(0) }
    var views by remember { mutableStateOf(0) }
    val mine = userId == SB.uid
    val cur = list[idx.coerceIn(0, list.size - 1)]
    val owner = Store.users[userId]

    LaunchedEffect(idx) {
        val st = list[idx.coerceIn(0, list.size - 1)]
        if (!mine) {
            try {
                withContext(Dispatchers.IO) { SB.viewStatus(st.id) }
            } catch (_: Exception) {
            }
        } else {
            try {
                views = withContext(Dispatchers.IO) { SB.statusViewCounts(listOf(st.id))[st.id] ?: 0 }
            } catch (_: Exception) {
            }
        }
        delay(5000)
        if (idx < list.size - 1) idx += 1 else Store.nav = Nav.Home
    }

    Box(Modifier.fillMaxSize().background(if (cur.kind == "image") Color.Black else C.Bg)) {
        if (cur.kind == "image") {
            AsyncImage(model = SB.mediaUrl(cur.mediaPath ?: ""), contentDescription = "Status", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(statusBg(cur.bg)), contentAlignment = Alignment.Center) {
                Text(cur.body, color = C.Text, fontSize = 26.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(34.dp))
            }
        }
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize().clickable { if (idx > 0) idx -= 1 else Store.nav = Nav.Home })
            Box(Modifier.weight(1f).fillMaxSize().clickable { if (idx < list.size - 1) idx += 1 else Store.nav = Nav.Home })
        }
        Column(Modifier.fillMaxSize().padding(top = 40.dp, bottom = 26.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in list.indices) {
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= idx) C.Text else C.Muted.copy(alpha = 0.4f)))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(owner, "?", userId, 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (mine) "My status" else (owner?.name() ?: "User"), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(ago(parseTs(cur.createdAt)), color = C.Muted, fontSize = 11.sp)
                }
                Text("✕", color = C.Text, fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(8.dp))
            }
            Spacer(Modifier.weight(1f))
            if (cur.kind == "image" && cur.body.isNotBlank()) {
                Text(cur.body, color = Color.White, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(14.dp))
            }
            if (mine) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("👁 $views views", color = C.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("DELETE", color = C.Danger, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                        Store.scope.launch {
                            try {
                                withContext(Dispatchers.IO) { SB.deleteStatus(cur.id) }
                                Store.loadStatuses()
                                Store.nav = Nav.Home
                            } catch (e: Exception) {
                                toast(ctx, e.message ?: "Could not delete")
                            }
                        }
                    }.padding(8.dp))
                }
            }
        }
    }
}
