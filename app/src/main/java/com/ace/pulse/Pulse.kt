package com.ace.pulse

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object C {
    val Bg = Color(0xFF06121F)
    val Bg2 = Color(0xFF0A1A2E)
    val Card = Color(0xFF0E2238)
    val Card2 = Color(0xFF12304C)
    val Border = Color(0xFF1D3B5C)
    val Emerald = Color(0xFF10B981)
    val Mint = Color(0xFF34D399)
    val Gold = Color(0xFFF2C14E)
    val Text = Color(0xFFEAF4FF)
    val Muted = Color(0xFF8FA6C2)
    val Dim = Color(0xFF4F6B8A)
    val Danger = Color(0xFFEF4444)
    val Blue = Color(0xFF60A5FA)
    val Violet = Color(0xFFA78BFA)
    val Rose = Color(0xFFF472B6)
    val Cyan = Color(0xFF22D3EE)
    val Ink = Color(0xFF04130C)
}

val PulseScheme = darkColorScheme(
    primary = C.Emerald,
    onPrimary = C.Ink,
    primaryContainer = C.Card2,
    onPrimaryContainer = C.Text,
    secondary = C.Gold,
    onSecondary = Color(0xFF1B1300),
    secondaryContainer = C.Card,
    onSecondaryContainer = C.Text,
    background = C.Bg,
    onBackground = C.Text,
    surface = C.Card,
    onSurface = C.Text,
    surfaceVariant = C.Card2,
    onSurfaceVariant = C.Muted,
    outline = C.Border,
    error = C.Danger,
    onError = Color.White
)

@Composable
fun PulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PulseScheme, typography = Typography(), content = content)
}

fun toast(ctx: Context, msg: String) {
    try {
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
    }
}

fun sha256(s: String): String {
    val d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
    val sb = StringBuilder()
    for (b in d) sb.append(String.format("%02x", b))
    return sb.toString()
}

fun pinHash(pin: String): String = sha256("pulse:" + pin)

private val isoOut: SimpleDateFormat get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
private val isoIn: SimpleDateFormat get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

fun nowIso(): String = isoOut.format(Date())

fun isoFrom(ts: Long): String = isoOut.format(Date(ts))

fun parseTs(s: String?): Long {
    if (s.isNullOrBlank()) return 0L
    return try {
        val clean = s.substringBefore('.').substringBefore('+').trimEnd('Z')
        isoIn.parse(clean)?.time ?: 0L
    } catch (_: Exception) {
        0L
    }
}

fun ago(ts: Long): String {
    if (ts <= 0L) return ""
    val diff = System.currentTimeMillis() - ts
    val m = diff / 60000
    return when {
        m < 1 -> "just now"
        m < 60 -> "${m}m ago"
        m < 1440 -> "${m / 60}h ago"
        m < 2880 -> "yesterday"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ts))
    }
}

fun clock(ts: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))

fun dayLabel(ts: Long): String {
    val cal = Calendar.getInstance()
    val now = Calendar.getInstance()
    cal.timeInMillis = ts
    val sameYear = cal.get(Calendar.YEAR) == now.get(Calendar.YEAR)
    val sameDay = sameYear && cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    return when {
        sameDay -> "Today"
        sameYear -> SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(ts))
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ts))
    }
}

fun fmtSize(b: Long): String = when {
    b >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
}

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        toast(ctx, "Could not open link")
    }
}

fun mentionsMe(body: String): Boolean {
    val u = SB.username
    if (u.isBlank()) return false
    if (Regex("(?i)@all(?![A-Za-z0-9_])").containsMatchIn(body)) return true
    return Regex("(?i)@" + Regex.escape(u) + "(?![A-Za-z0-9_])").containsMatchIn(body)
}

fun avatarColor(seed: String): Color {
    val palette = listOf(C.Emerald, C.Gold, C.Blue, C.Rose, C.Violet, C.Cyan, Color(0xFFF97316), Color(0xFF84CC16))
    var h = 0
    for (ch in seed) h = (h * 31 + ch.code) and 0x7fffffff
    return palette[h % palette.size]
}

val WALLPAPERS = listOf("ink", "emerald", "gold", "dusk", "rose")

@Composable
fun WallpaperBg(key: String, content: @Composable () -> Unit) {
    val brush = when (key) {
        "emerald" -> Brush.linearGradient(listOf(Color(0xFF04160F), Color(0xFF0A2B1D), C.Bg))
        "gold" -> Brush.linearGradient(listOf(Color(0xFF1A1204), Color(0xFF0E2238), C.Bg))
        "dusk" -> Brush.linearGradient(listOf(Color(0xFF1A1030), Color(0xFF0E2238), C.Bg))
        "rose" -> Brush.linearGradient(listOf(Color(0xFF2A0F1E), Color(0xFF0E2238), C.Bg))
        else -> Brush.linearGradient(listOf(Color(0xFF071523), C.Bg))
    }
    Box(Modifier.fillMaxSize().background(brush)) { content() }
}
