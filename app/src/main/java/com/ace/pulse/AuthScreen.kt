package com.ace.pulse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AuthScreen() {
    var mode by remember { mutableStateOf(0) }
    var username by remember { mutableStateOf("") }
    var display by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    WallpaperBg("ink") {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PulseLogo(104.dp)
            Spacer(Modifier.height(10.dp))
            Text("PULSE", color = C.Gold, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, letterSpacing = 8.sp)
            Text("Private messaging, synced live", color = C.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(22.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(C.Card).padding(16.dp)) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Bg2).padding(4.dp)) {
                    AuthTab("LOG IN", mode == 0, Modifier.weight(1f)) {
                        mode = 0
                        error = null
                    }
                    AuthTab("SIGN UP", mode == 1, Modifier.weight(1f)) {
                        mode = 1
                        error = null
                    }
                }
                Spacer(Modifier.height(14.dp))
                PField(
                    username,
                    { username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(20); error = null },
                    "Username",
                    Modifier.fillMaxWidth()
                )
                if (mode == 1) {
                    Spacer(Modifier.height(10.dp))
                    PField(display, { display = it.take(30) }, "Display name", Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                PField(password, { password = it; error = null }, "Password", Modifier.fillMaxWidth(), password = true)
                if (mode == 1) {
                    Spacer(Modifier.height(6.dp))
                    Text("3-20 letters, numbers or underscore. Password 6+ characters.", color = C.Dim, fontSize = 11.sp)
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error ?: "", color = C.Danger, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                PButton(
                    if (busy) "PLEASE WAIT..." else if (mode == 1) "CREATE ACCOUNT" else "LOG IN",
                    {
                        if (busy) {
                            return@PButton
                        }
                        val u = username.trim()
                        if (u.length < 3) {
                            error = "Username must be at least 3 characters"
                            return@PButton
                        }
                        if (password.length < 6) {
                            error = "Password must be at least 6 characters"
                            return@PButton
                        }
                        busy = true
                        error = null
                        Store.scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    if (mode == 1) SB.signup(u, password, display.trim()) else SB.login(u, password)
                                }
                                busy = false
                                Store.onLoggedIn()
                            } catch (e: Exception) {
                                busy = false
                                error = e.message ?: "Something went wrong"
                            }
                        }
                    },
                    Modifier.fillMaxWidth(),
                    enabled = !busy
                )
            }
            Spacer(Modifier.height(14.dp))
            Text("Synced across phones with Supabase", color = C.Dim, fontSize = 11.sp)
        }
    }
}

@Composable
private fun AuthTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(if (selected) C.Emerald else C.Bg2).clickable { onClick() }.padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) C.Ink else C.Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
    }
}
