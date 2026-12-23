package com.ace.pulse

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun replyLabel(m: Message?): String {
    if (m == null) return "Replying to a message"
    if (m.deletedForAll) return "This message was deleted"
    return when (m.kind) {
        "image" -> "Photo"
        "voice" -> "Voice note"
        "file" -> m.mediaName ?: "File"
        "sticker" -> m.body
        "gif" -> "GIF"
        "poll" -> "Poll: " + m.body
        "contact" -> "Contact: " + m.body
        else -> m.body
    }
}

fun formatDur(ms: Int): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

fun isEmojiOnly(text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty() || t.length > 12) return false
    var count = 0
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        if (cp == 0x20 || cp == 0x200D || cp == 0xFE0F) { i += Character.charCount(cp); continue }
        if (cp < 0x80) return false
        if (Character.isLetterOrDigit(cp)) return false
        count++
        i += Character.charCount(cp)
    }
    return count in 1..6
}

fun highlightMentions(text: String): AnnotatedString {
    val my = SB.username.lowercase()
    return buildAnnotatedString {
        fun plain(s: String) {
            var i = 0
            while (i < s.length) {
                if (s[i] == '@') {
                    var j = i + 1
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_')) j++
                    val token = s.substring(i, j)
                    if (token.length > 1) {
                        val isMe = token.substring(1).equals(my, ignoreCase = true) || token.equals("@all", ignoreCase = true)
                        pushStyle(SpanStyle(color = if (isMe) C.Gold else C.Mint, fontWeight = FontWeight.Bold))
                        append(token)
                        pop()
                        i = j
                        continue
                    }
                }
                append(s[i])
                i++
            }
        }
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '*' || ch == '_' || ch == '~' || ch == '`') {
                val close = text.indexOf(ch, i + 1)
                if (close > i + 1 && (ch == '`' || !text.substring(i + 1, close).contains('\n'))) {
                    val inner = text.substring(i + 1, close)
                    pushStyle(
                        when (ch) {
                            '*' -> SpanStyle(fontWeight = FontWeight.Bold)
                            '_' -> SpanStyle(fontStyle = FontStyle.Italic)
                            '~' -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                            else -> SpanStyle(fontFamily = FontFamily.Monospace, color = C.Mint)
                        }
                    )
                    plain(inner)
                    pop()
                    i = close + 1
                    continue
                }
            }
            plain(ch.toString())
            i++
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(msg: Message, chat: Chat, isGroup: Boolean, replyMsg: Message?, onLongPress: () -> Unit, onOpenImage: (String) -> Unit, onReact: (String) -> Unit, selecting: Boolean = false, picked: Boolean = false) {
    val mine = msg.senderId == SB.uid
    if (msg.kind == "system") {
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            Text(msg.body, color = C.Muted, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.Card).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        return
    }
    val sender = Store.users[msg.senderId]
    val shape = if (msg.kind == "sticker") RoundedCornerShape(12.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = if (mine) 4.dp else 18.dp, bottomStart = if (mine) 18.dp else 4.dp)
    val bg: Color = when {
        msg.kind == "sticker" -> Color.Transparent
        mine -> C.Emerald
        else -> C.Card
    }
    val metaColor = if (mine && msg.kind != "sticker") C.Ink.copy(alpha = 0.62f) else C.Muted

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (selecting) {
            Text(if (picked) "☑" else "☐", color = if (picked) C.Emerald else C.Muted, fontSize = 18.sp, modifier = Modifier.padding(end = 4.dp, bottom = 6.dp))
        }
        if (!mine && isGroup) {
            UserAvatar(sender, "?", msg.senderId, 28.dp)
            Spacer(Modifier.width(6.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 292.dp)) {
            if (!mine && isGroup) {
                Text(sender?.name() ?: "Unknown", color = avatarColor(msg.senderId), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
            }
            if (!mine && msg.kind == "text" && !msg.deletedForAll && mentionsMe(msg.body)) {
                Text("MENTIONED YOU", color = C.Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp))
            }
            Column(
                Modifier.clip(shape).background(bg).combinedClickable(onClick = { if (selecting) onLongPress() }, onLongClick = onLongPress).padding(if (msg.kind == "sticker") 2.dp else 9.dp)
            ) {
                if (msg.forwarded) Text("↪ Forwarded", color = metaColor, fontSize = 10.sp, fontStyle = FontStyle.Italic)
                if (msg.replyTo != null) ReplyQuote(replyMsg, mine, msg.kind == "sticker")
                when (msg.kind) {
                    "image" -> {
                        if (msg.deletedForAll || msg.mediaPath == null) DeletedText()
                        else AsyncImage(model = SB.mediaUrl(msg.mediaPath ?: ""), contentDescription = "Photo", contentScale = ContentScale.Crop, modifier = Modifier.widthIn(max = 230.dp).heightIn(min = 80.dp, max = 300.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenImage(msg.mediaPath ?: "") })
                    }
                    "gif" -> {
                        if (msg.deletedForAll || msg.body.isBlank()) DeletedText()
                        else AsyncImage(model = msg.body, contentDescription = "GIF", contentScale = ContentScale.Crop, modifier = Modifier.widthIn(max = 230.dp).heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)))
                    }
                    "file" -> FileRow(msg)
                    "voice" -> VoicePlayer(msg)
                    "sticker" -> Text(msg.body, fontSize = 54.sp)
                    "poll" -> PollBlock(msg, mine)
                    "contact" -> {
                        val u = Store.users.values.firstOrNull { it.username == msg.body }
                        Column(Modifier.widthIn(max = 230.dp).clip(RoundedCornerShape(12.dp)).background(if (mine) C.Ink.copy(alpha = 0.1f) else C.Card2).clickable { if (u != null) Store.startDmAndOpen(u.id) }.padding(8.dp)) {
                            Text("CONTACT CARD", color = if (mine) C.Ink.copy(alpha = 0.72f) else C.Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                UserAvatar(u, u?.name() ?: msg.body, u?.id ?: msg.body, 36.dp)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(u?.name() ?: msg.body, color = if (mine) C.Ink else C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text("@" + msg.body, color = if (mine) C.Ink.copy(alpha = 0.72f) else C.Muted, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("Tap to message", color = if (mine) C.Ink.copy(alpha = 0.62f) else C.Emerald, fontSize = 10.sp)
                        }
                    }
                    else -> if (msg.deletedForAll) DeletedText()
                    else if (isEmojiOnly(msg.body)) Text(msg.body, fontSize = 40.sp, modifier = Modifier.padding(vertical = 2.dp))
                    else if (msg.body.any { it == '@' || it == '*' || it == '_' || it == '~' || it == '`' }) Text(highlightMentions(msg.body), color = C.Text, fontSize = Store.msgFontSize)
                    else Text(msg.body, color = C.Text, fontSize = Store.msgFontSize)
                }
                Row(Modifier.align(Alignment.End).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (msg.starred) Text("★ ", color = if (mine && msg.kind != "sticker") C.Ink else C.Gold, fontSize = 10.sp)
                    if (msg.editedAt != null && !msg.deletedForAll) Text("edited ", color = metaColor, fontSize = 10.sp)
                    Text(clock(parseTs(msg.createdAt)), color = metaColor, fontSize = 10.sp)
                    if (mine && msg.kind != "sticker") {
                        Spacer(Modifier.width(4.dp))
                        Ticks(msg, chat)
                    }
                }
            }
            if (msg.reactions.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                val groups = msg.reactions.groupingBy { it.emoji }.eachCount()
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((emoji, count) in groups) {
                        val mineReact = msg.reactions.any { it.userId == SB.uid && it.emoji == emoji }
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(if (mineReact) C.Emerald.copy(alpha = 0.25f) else C.Card2).clickable { onReact(emoji) }.padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(if (count > 1) "$emoji $count" else emoji, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeletedText() {
    Text("This message was deleted", color = C.Muted, fontSize = 14.sp, fontStyle = FontStyle.Italic)
}

@Composable
private fun ReplyQuote(msg: Message?, mine: Boolean, onSticker: Boolean) {
    val col = if (mine && !onSticker) C.Ink.copy(alpha = 0.75f) else C.Muted
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (mine && !onSticker) C.Ink.copy(alpha = 0.10f) else C.Bg2).padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(msg?.let { Store.users[it.senderId]?.name() ?: if (it.senderId == SB.uid) "You" else "Reply" } ?: "Reply", color = C.Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(replyLabel(msg), color = col, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Ticks(msg: Message, chat: Chat) {
    val others = chat.members.filter { it.id != SB.uid }
    if (others.isEmpty()) {
        Text("✓", color = C.Ink.copy(alpha = 0.55f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        return
    }
    val sentTs = parseTs(msg.createdAt)
    val allDelivered = others.all { (parseTs(it.lastDeliveredAt) >= sentTs - 2500L) || (parseTs(it.lastReceiptAt) >= sentTs - 2500L) }
    val allRead = others.all { it.privacyReceipts != "nobody" && parseTs(it.lastReceiptAt) >= sentTs - 2500L }
    val txt = if (allDelivered) "✓✓" else "✓"
    val col = when {
        allRead -> C.Ink
        allDelivered -> C.Ink.copy(alpha = 0.75f)
        else -> C.Ink.copy(alpha = 0.5f)
    }
    Text(txt, color = col, fontSize = 11.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun FileRow(msg: Message) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier.width(220.dp).clickable {
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        val path = msg.mediaPath ?: throw ApiException(404, "No file")
                        SB.download(path)
                    }
                    val name = (msg.mediaName ?: "file").replace("[^A-Za-z0-9._-]".toRegex(), "_").ifBlank { "file" }
                    val dir = File(ctx.cacheDir, "open")
                    dir.mkdirs()
                    val f = File(dir, name)
                    f.writeBytes(bytes)
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, msg.mediaMime ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(i)
                } catch (e: Exception) {
                    toast(ctx, "Could not open this file")
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("📄", fontSize = 24.sp)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(msg.mediaName ?: msg.body.ifBlank { "File" }, color = C.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(fmtSize(msg.mediaSize), color = C.Muted, fontSize = 10.sp)
        }
    }
}

@Composable
fun VoicePlayer(msg: Message) {
    val ctx = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var speed by remember { mutableStateOf(1f) }
    val bars = remember(msg.id) {
        (msg.mediaWaveform ?: "").split(",").mapNotNull { it.trim().toIntOrNull() }.ifEmpty { listOf(3, 5, 7, 5, 8, 4, 6, 3, 5, 7, 4, 6) }.take(30)
    }
    DisposableEffect(msg.id) {
        onDispose {
            try {
                player?.release()
            } catch (_: Exception) {
            }
        }
    }
    if (playing) {
        LaunchedEffect(playing, msg.id) {
            while (playing) {
                val mp = player
                if (mp != null) {
                    try {
                        val dur = mp.duration.coerceAtLeast(1)
                        progress = (mp.currentPosition.toFloat() / dur).coerceIn(0f, 1f)
                    } catch (_: Exception) {
                    }
                }
                delay(180)
            }
        }
    }
    Row(Modifier.width(220.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(C.Gold).clickable {
                if (playing) {
                    try {
                        player?.pause()
                    } catch (_: Exception) {
                    }
                    playing = false
                } else {
                    try {
                        var mp = player
                        if (mp == null) {
                            val path = msg.mediaPath ?: return@clickable
                            mp = MediaPlayer()
                            mp.setDataSource(ctx, Uri.parse(SB.mediaUrl(path)), mapOf("apikey" to SB.ANON, "Authorization" to "Bearer " + (SB.token ?: SB.ANON)))
                            mp.prepare()
                            mp.setOnCompletionListener {
                                playing = false
                                progress = 1f
                            }
                            player = mp
                        }
                        mp.start()
                        try {
                            mp.playbackParams = mp.playbackParams.setSpeed(speed)
                        } catch (_: Exception) {
                        }
                        playing = true
                    } catch (e: Exception) {
                        toast(ctx, "Can't play this voice note")
                    }
                }
            },
            contentAlignment = Alignment.Center
        ) {
            Text(if (playing) "II" else "▶", color = C.Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1f).height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((idx, v) in bars.withIndex()) {
                val h = (4 + v.coerceIn(1, 9) * 2.3f).dp
                Box(Modifier.width(3.dp).height(h).clip(RoundedCornerShape(2.dp)).background(if (idx.toFloat() / bars.size <= progress) C.Gold else C.Muted.copy(alpha = 0.55f)))
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(formatDur(msg.mediaDurationMs), color = C.Muted, fontSize = 10.sp)
        Spacer(Modifier.width(6.dp))
        Text(
            if (speed == 1f) "1x" else if (speed < 2f) "1.5x" else "2x",
            color = C.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(C.Card2).clickable {
                speed = when {
                    speed < 1.4f -> 1.5f
                    speed < 2f -> 2f
                    else -> 1f
                }
                val mp = player
                if (mp != null) {
                    try {
                        mp.playbackParams = mp.playbackParams.setSpeed(speed)
                    } catch (_: Exception) {
                    }
                }
            }.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}


@Composable
fun PollBlock(msg: Message, mine: Boolean) {
    val poll = msg.poll
    val textCol = if (mine) C.Ink else C.Text
    val subCol = if (mine) C.Ink.copy(alpha = 0.7f) else C.Muted
    val opts = poll?.options ?: emptyList()
    val votes = poll?.votes ?: emptyList()
    val total = votes.size
    val myVote = votes.firstOrNull { it.userId == SB.uid }?.optionIdx
    Column(Modifier.width(236.dp)) {
        Text("POLL", color = subCol, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(3.dp))
        Text(poll?.question?.ifBlank { msg.body } ?: msg.body, color = textCol, fontSize = Store.msgFontSize, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        for ((idx, opt) in opts.withIndex()) {
            val count = votes.count { it.optionIdx == idx }
            val pct = if (total == 0) 0f else count.toFloat() / total
            val selected = myVote == idx
            Box(
                Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (mine) C.Ink.copy(alpha = 0.10f) else C.Card2)
                    .clickable(enabled = poll != null) { poll?.let { Store.votePoll(msg.chatId, it.messageId, idx) } }
            ) {
                if (count > 0) {
                    Box(Modifier.fillMaxWidth(pct.coerceAtLeast(0.12f)).height(30.dp).clip(RoundedCornerShape(9.dp)).background(if (mine) C.Ink.copy(alpha = 0.20f) else C.Emerald.copy(alpha = 0.30f)))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(opt, color = textCol, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (selected) Text("✓ ", color = if (mine) C.Ink else C.Mint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("$count", color = subCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            if (total == 0) "Tap an option to vote" else "$total vote" + (if (total == 1) "" else "s") + (if (myVote == null) " · tap to vote" else ""),
            color = subCol, fontSize = 10.sp
        )
    }
}
