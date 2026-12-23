package com.ace.pulse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

fun callClock(ms: Long): String {
    val total = (ms / 1000L).toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return (if (m < 10) "0" else "") + m + ":" + (if (s < 10) "0" else "") + s
}

@Composable
fun CallOverlay() {
    val c = Store.call ?: return
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(c.callId, c.status) {
        while (c.status == "connected") {
            delay(1000)
            tick = System.currentTimeMillis()
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xF206121F)).clickable { }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PulseLogo(96.dp)
            Spacer(Modifier.height(14.dp))
            Text(if (c.kind == "video") "VIDEO CALL" else "VOICE CALL", color = C.Gold, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 4.sp)
            Spacer(Modifier.height(8.dp))
            Text(c.peerName, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            Spacer(Modifier.height(6.dp))
            val status = when {
                c.status == "incoming" -> "Incoming " + (if (c.kind == "video") "video" else "voice") + " call"
                c.status == "connected" -> "Connected · " + callClock(tick - c.startedAt)
                else -> "Calling " + c.peerName + "..."
            }
            Text(status, color = if (c.status == "connected") C.Mint else C.Muted, fontSize = 14.sp)
            Spacer(Modifier.height(28.dp))
            if (c.status == "incoming") {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PButton("DECLINE", { Store.declineCall() }, Modifier.clip(RoundedCornerShape(14.dp)), color = C.Danger, textColor = Color.White)
                    PButton("ACCEPT", { Store.acceptCall() })
                }
            } else {
                PButton(if (c.outgoing && c.status == "ringing") "CANCEL CALL" else "END CALL", { Store.endCall() }, color = C.Danger, textColor = Color.White)
            }
        }
    }
}
