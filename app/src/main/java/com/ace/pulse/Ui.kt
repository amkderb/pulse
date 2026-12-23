package com.ace.pulse

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.json.JSONObject

@Composable
fun PulseLogo(size: Dp = 92.dp) {
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(initialValue = 0f, targetValue = 1f, animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "p")
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension / 2f
        drawCircle(C.Emerald.copy(alpha = 0.30f * (1f - p)), radius = r * (0.55f + 0.45f * p), center = c, style = Stroke(width = 3.dp.toPx()))
        val p2 = (p + 0.5f) % 1f
        drawCircle(C.Gold.copy(alpha = 0.35f * (1f - p2)), radius = r * (0.55f + 0.45f * p2), center = c, style = Stroke(width = 3.dp.toPx()))
        drawCircle(C.Card2, radius = r * 0.54f, center = c)
        drawCircle(C.Emerald, radius = r * 0.54f, center = c, style = Stroke(width = 4.dp.toPx()))
        val path = Path().apply {
            moveTo(c.x - r * 0.32f, c.y)
            lineTo(c.x - r * 0.12f, c.y)
            lineTo(c.x - r * 0.04f, c.y - r * 0.24f)
            lineTo(c.x + r * 0.06f, c.y + r * 0.22f)
            lineTo(c.x + r * 0.14f, c.y)
            lineTo(c.x + r * 0.32f, c.y)
        }
        drawPath(path, C.Gold, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun PButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = C.Emerald, textColor: Color = C.Ink) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (enabled) Brush.horizontalGradient(listOf(color, color.copy(alpha = 0.82f))) else Brush.horizontalGradient(listOf(C.Card2, C.Card2)))
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 13.dp, horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (enabled) textColor else C.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 1.sp)
    }
}

@Composable
fun PField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        placeholder = { Text(placeholder, color = C.Dim) },
        singleLine = singleLine,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = C.Emerald,
            unfocusedBorderColor = C.Border,
            focusedContainerColor = C.Card,
            unfocusedContainerColor = C.Card,
            cursorColor = C.Emerald,
            focusedTextColor = C.Text,
            unfocusedTextColor = C.Text
        )
    )
}

@Composable
fun Avatar(name: String, path: String?, id: String, size: Dp = 44.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(avatarColor(id + name)),
        contentAlignment = Alignment.Center
    ) {
        if (!path.isNullOrBlank()) {
            AsyncImage(model = SB.mediaUrl(path), contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(name.take(1).uppercase().ifBlank { "?" }, color = C.Ink, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
        }
    }
}

@Composable
fun UserAvatar(user: User?, name: String, id: String, size: Dp = 44.dp) {
    Avatar(name = user?.name() ?: name, path = user?.avatarPath, id = user?.id ?: id, size = size)
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = C.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp))
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = true) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Card,
        title = { Text(title, color = C.Text, fontWeight = FontWeight.Bold) },
        text = { Text(body, color = C.Muted) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = if (danger) C.Danger else C.Emerald, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}

@Composable
fun PinDialog(title: String, hint: String, confirmLabel: String = "UNLOCK", onDismiss: () -> Unit, onOk: (String) -> Boolean) {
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
                PField(pin, { pin = it.filter { ch -> ch.isDigit() }.take(8); err = null }, "PIN", Modifier.fillMaxWidth(), keyboardType = KeyboardType.NumberPassword, password = true)
                if (err != null) Text(err ?: "", color = C.Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { if (onOk(pin)) onDismiss() else err = "Wrong PIN" }) { Text(confirmLabel, color = C.Emerald, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = C.Muted) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(title: String? = null, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.Card) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 26.dp, top = 2.dp)) {
            if (title != null) Text(title, color = C.Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
fun MenuRow(label: String, emoji: String, onClick: () -> Unit, color: Color = C.Text) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(emoji, fontSize = 18.sp, modifier = Modifier.width(32.dp))
        Text(label, color = color, fontSize = 15.sp)
    }
}

@Composable
fun ChoiceChips(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) C.Emerald else C.Card2).clickable { onPick(value) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (on) C.Ink else C.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PulseLogo(80.dp)
        Spacer(Modifier.height(10.dp))
        Text(title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(4.dp))
        Text(sub, color = C.Muted, fontSize = 13.sp)
    }
}
