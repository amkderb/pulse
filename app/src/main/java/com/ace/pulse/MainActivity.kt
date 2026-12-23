package com.ace.pulse

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.ImageLoaderFactory

class PulseApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        SB.init(this)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { SB.mediaHttp }
        .crossfade(true)
        .build()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent { PulseTheme { PulseRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val cid = i?.getStringExtra("open_chat")
        if (!cid.isNullOrBlank() && SB.loggedIn) Store.pendingOpenChat = cid
    }

    override fun onResume() {
        super.onResume()
        if (Store.pickingFile) {
            Store.pickingFile = false
        } else {
            Store.onAppResume()
        }
    }
}

@Composable
fun PulseRoot() {
    val loggedIn = Store.loggedIn
    val locked = Store.locked
    val nav = Store.nav
    val pending = Store.pendingOpenChat
    LaunchedEffect(loggedIn) {
        if (loggedIn) Store.boot()
    }
    LaunchedEffect(pending, locked) {
        if (pending != null && loggedIn && !locked) {
            Store.pendingOpenChat = null
            Store.openChat(pending)
        }
    }
    Box(Modifier.fillMaxSize()) {
        when {
            !loggedIn -> AuthScreen()
            locked -> LockGate()
            nav is Nav.Home -> HomeScreen()
            nav is Nav.Chat -> ChatScreen(nav.id)
            nav is Nav.ChatInfo -> ChatInfoScreen(nav.id)
            nav is Nav.StatusView -> StatusViewerScreen(nav.userId)
            nav is Nav.NewGroup -> NewGroupScreen()
            nav is Nav.Starred -> StarredScreen()
            nav is Nav.Blocked -> BlockedScreen()
            nav is Nav.Reminders -> RemindersScreen()
            nav is Nav.Folders -> FoldersScreen()
            nav is Nav.QuickReplies -> QuickRepliesScreen()
        }
        if (Store.call != null) CallOverlay()
    }
}

@Composable
fun LockGate() {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    WallpaperBg("ink") {
        Column(
            Modifier.fillMaxSize().padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PulseLogo(100.dp)
            Spacer(Modifier.height(10.dp))
            Text("PULSE", color = C.Gold, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, letterSpacing = 6.sp)
            Text("App locked, enter your passcode", color = C.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(20.dp))
            PField(pin, { pin = it.filter { ch -> ch.isDigit() }.take(8); err = null }, "Passcode", Modifier.fillMaxWidth(), keyboardType = KeyboardType.NumberPassword, password = true)
            if (err != null) Text(err ?: "", color = C.Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            PButton("UNLOCK", {
                if (Store.unlock(pin)) {
                    pin = ""
                    err = null
                } else {
                    err = "Wrong passcode"
                }
            }, Modifier.fillMaxWidth())
        }
    }
}

class PulseService : Service() {
    override fun onCreate() {
        super.onCreate()
        Notify.ensure(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(1001, Notify.service(this))
        } catch (_: Exception) {
        }
        if (SB.loggedIn) Store.ensureBackground()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, PulseService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, PulseService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

object Notify {
    const val CH_ID = "pulse_messages"
    const val CH_SVC = "pulse_service"

    fun ensure(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CH_ID, "Messages", NotificationManager.IMPORTANCE_HIGH).apply { description = "New Pulse messages" })
            nm.createNotificationChannel(NotificationChannel(CH_SVC, "Connection", NotificationManager.IMPORTANCE_MIN).apply { description = "Keeps Pulse connected" })
        }
    }

    fun message(ctx: Context, chatId: String, title: String, body: String) {
        ensure(ctx)
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("open_chat", chatId)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
            val pi = PendingIntent.getActivity(ctx, chatId.hashCode(), intent, flags)
            val n = NotificationCompat.Builder(ctx, CH_ID)
                .setSmallIcon(R.drawable.ic_stat_pulse)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(chatId.hashCode(), n)
        } catch (_: Exception) {
        }
    }

    fun service(ctx: Context): Notification {
        ensure(ctx)
        return NotificationCompat.Builder(ctx, CH_SVC)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("Pulse connected")
            .setContentText("Messages arrive live")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }
}
