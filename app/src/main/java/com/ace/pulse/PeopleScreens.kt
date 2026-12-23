package com.ace.pulse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun PersonRow(user: User, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        UserAvatar(user, "?", user.id, 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(user.name(), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@" + user.username + (if (user.bio.isNotBlank()) " · " + user.bio else ""), color = C.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("CHAT ›", color = C.Emerald, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
fun PeopleScreen() {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(listOf<User>()) }
    var searching by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            searching = false
            err = null
            return@LaunchedEffect
        }
        searching = true
        err = null
        delay(350)
        try {
            results = withContext(Dispatchers.IO) { SB.searchUsers(q) }
        } catch (e: Exception) {
            results = emptyList()
            err = e.message ?: "Search failed"
        }
        searching = false
    }
    val contacts = Store.chats.flatMap { it.members }.filter { it.id != SB.uid }.distinctBy { it.id }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("PEOPLE", color = C.Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 3.sp, modifier = Modifier.weight(1f))
            Text("＋ NEW GROUP", color = C.Emerald, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.NewGroup }.padding(8.dp))
        }
        PField(query, { query = it }, "Search @username or name", Modifier.fillMaxWidth().padding(horizontal = 14.dp))
        Spacer(Modifier.size(6.dp))
        if (query.isBlank()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text("Find your friends", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.size(4.dp))
                    Text("Type their @username to find them, then start a chat. Messages and photos sync live between phones through Supabase.", color = C.Muted, fontSize = 13.sp)
                    Spacer(Modifier.size(10.dp))
                    PButton("NEW GROUP", { Store.nav = Nav.NewGroup }, Modifier.fillMaxWidth(), color = C.Card2, textColor = C.Mint)
                    Spacer(Modifier.size(14.dp))
                    Text("Join a group", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.size(4.dp))
                    Text("Got a 6-letter invite code from a group admin? Enter it here.", color = C.Muted, fontSize = 13.sp)
                    Spacer(Modifier.size(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PField(joinCode, { joinCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) }, "Group code", Modifier.weight(1f))
                        Spacer(Modifier.size(8.dp))
                        PButton(if (joining) "..." else "JOIN", {
                            if (joinCode.length >= 4 && !joining) {
                                joining = true
                                Store.joinGroup(joinCode) { err ->
                                    joining = false
                                    if (err != null) toast(ctx, err) else joinCode = ""
                                }
                            }
                        }, Modifier, enabled = joinCode.length >= 4 && !joining)
                    }
                }
                if (contacts.isNotEmpty()) {
                    SectionTitle("PEOPLE YOU CHAT WITH")
                    for (c in contacts) PersonRow(c) { Store.startDmAndOpen(c.id) }
                }
                Spacer(Modifier.size(20.dp))
            }
        } else {
            if (searching) {
                Text("Searching...", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            } else if (err != null) {
                Text(err ?: "", color = C.Danger, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            } else if (results.isEmpty()) {
                Text("No one found for \"$query\"", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(results, key = { it.id }) { u -> PersonRow(u) { Store.startDmAndOpen(u.id) } }
                }
            }
        }
    }
}

@Composable
fun NewGroupScreen() {
    BackHandler { Store.nav = Nav.Home }
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<User>()) }
    LaunchedEffect(q) {
        if (q.isNotBlank()) {
            delay(350)
            try {
                results = withContext(Dispatchers.IO) { SB.searchUsers(q) }
            } catch (_: Exception) {
                results = emptyList()
            }
        } else {
            results = emptyList()
        }
    }
    val contacts = Store.chats.flatMap { it.members }.filter { it.id != SB.uid }.distinctBy { it.id }
    val list = if (q.isNotBlank()) results else contacts
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(Modifier.fillMaxWidth().background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 22.sp, color = C.Text, modifier = Modifier.clip(CircleShape).clickable { Store.nav = Nav.Home }.padding(horizontal = 10.dp, vertical = 2.dp))
            Text("NEW GROUP", color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
        }
        Column(Modifier.weight(1f)) {
            PField(name, { name = it }, "Group name", Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp))
            PField(q, { q = it }, "Search people to add", Modifier.fillMaxWidth().padding(horizontal = 14.dp))
            Text("${selected.size} selected", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 2.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.id }) { u ->
                    val on = selected.contains(u.id)
                    Row(
                        Modifier.fillMaxWidth().clickable { if (on) selected.remove(u.id) else selected.add(u.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) C.Emerald else C.Card2), contentAlignment = Alignment.Center) {
                            if (on) Text("✓", color = C.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        UserAvatar(u, "?", u.id, 42.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(u.name(), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("@" + u.username, color = C.Muted, fontSize = 11.sp)
                        }
                    }
                }
                if (list.isEmpty()) item { Text(if (q.isBlank()) "No contacts yet, search for people above" else "No one found", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(16.dp)) }
            }
        }
        PButton("CREATE GROUP", {
            if (name.isNotBlank() && selected.isNotEmpty()) Store.createGroupAndOpen(name.trim(), selected.toList())
        }, Modifier.fillMaxWidth().padding(14.dp), enabled = name.isNotBlank() && selected.isNotEmpty())
    }
}
