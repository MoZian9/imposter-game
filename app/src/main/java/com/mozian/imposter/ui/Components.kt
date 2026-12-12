package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState

/** The owner's wordmark, drawn at its own aspect ratio, never stretched or recoloured. */
@Composable
fun PresenceDot(state: String, size: Int = 8) {
    val color = when (state) {
        "room" -> Palette.InRoom
        "on" -> Palette.Online
        else -> Palette.Offline
    }
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@Composable
fun Wordmark(widthDp: Int = 120, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.mozian.imposter.R.drawable.wordmark),
        contentDescription = "Imposter",
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier.width(widthDp.dp).aspectRatio(1214f / 661f)
    )
}

/** One rule for "is this an address yet": one @, something before it, and a real domain after it. */
fun validEmail(s: String): Boolean {
    val t = s.trim()
    if (t.length < 5 || t.any { it.isWhitespace() } || t.count { it == '@' } != 1) return false
    val user = t.substringBefore('@')
    val domain = t.substringAfter('@')
    return user.isNotEmpty() && domain.length >= 4 && domain.contains('.') &&
        !domain.startsWith('.') && !domain.endsWith('.') && !domain.contains("..")
}

val AvatarColors = listOf(Palette.Magenta, Palette.Sky, Palette.Mint, Palette.Amber, Palette.Plum, Palette.Gold)

@Composable
fun PrimaryButton(
    text: String,
    enabled: Boolean = true,
    color: Color = Palette.Magenta,
    contentColor: Color = Palette.BgDeep,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = contentColor,
            disabledContainerColor = Palette.Surface,
            disabledContentColor = Palette.TextDim
        ),
        modifier = Modifier.fillMaxWidth().height(56.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontSize = 18.sp, fontWeight = FontWeight.Black)
    }
}

/** Who made the game, said properly rather than as a bare line. English, so it is pinned left to right. */
@Composable
fun CreditLine() {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text("Developed By", style = MaterialTheme.typography.labelLarge, color = Palette.TextDim,
                fontWeight = FontWeight.Medium, letterSpacing = 1.5.sp)
            androidx.compose.foundation.layout.Spacer(Modifier.size(7.dp))
            Text("FRTS Apps", style = MaterialTheme.typography.titleLarge, color = Palette.Gold,
                fontWeight = FontWeight.Black, letterSpacing = 1.sp)
        }
    }
}

@Composable
fun GoogleButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp))
            .background(androidx.compose.ui.graphics.Color.White).clickable { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(com.mozian.imposter.R.drawable.ic_google),
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
        Text("الدخول بجوجل", color = androidx.compose.ui.graphics.Color(0xFF1F1F1F),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GhostButton(text: String, fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, Palette.SurfaceHi, RoundedCornerShape(14.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(text, style = MaterialTheme.typography.titleMedium, fontSize = fontSize, color = Palette.Text, maxLines = 1) }
}

@Composable
fun Field(value: String, onValueChange: (String) -> Unit, label: String, password: Boolean = false, keyboard: Int = 0,
          paste: Boolean = false, autofill: String = "", eye: Boolean = false, eyeOpen: Boolean = false,
          placeholder: String = "") {
    var shown by remember { mutableStateOf(eyeOpen) }
    val masked = password && !shown
    val options = androidx.compose.foundation.text.KeyboardOptions(
        keyboardType = when {
            autofill == "username" -> androidx.compose.ui.text.input.KeyboardType.Email
            password -> androidx.compose.ui.text.input.KeyboardType.Password
            else -> androidx.compose.ui.text.input.KeyboardType.Text
        },
        imeAction = if (autofill == "username") androidx.compose.ui.text.input.ImeAction.Next
                    else androidx.compose.ui.text.input.ImeAction.Done,
        autoCorrectEnabled = false
    )
    Column(Modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextDim,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = options,
            visualTransformation = if (masked) androidx.compose.ui.text.input.PasswordVisualTransformation()
                                   else androidx.compose.ui.text.input.VisualTransformation.None,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Palette.Gold,
                unfocusedBorderColor = Palette.SurfaceHi,
                focusedContainerColor = Palette.Surface,
                unfocusedContainerColor = Palette.Surface,
                focusedTextColor = Palette.Text,
                unfocusedTextColor = Palette.Text,
                cursorColor = Palette.Gold
            ),
            trailingIcon = if (eye && password) {
                {
                    Box(
                        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp))
                            .clickable { shown = !shown }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = if (shown) Icons.Filled.VisibilityOff
                                          else Icons.Filled.Visibility,
                            contentDescription = if (shown) "إخفاء الباسورد" else "إظهار الباسورد",
                            tint = Palette.Gold
                        )
                    }
                }
            } else if (paste) {
                {
                    // The code arrived by mail: one tap puts it in the field.
                    val cb = LocalClipboardManager.current
                    Box(
                        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp))
                            .background(Palette.SurfaceHi)
                            .clickable {
                                val t = cb.getText()?.text?.trim().orEmpty()
                                if (t.isNotEmpty()) onValueChange(t)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text("لصق", style = MaterialTheme.typography.labelMedium, color = Palette.Gold)
                    }
                }
            } else null,
            placeholder = if (placeholder.isNotBlank()) {
                { Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim) }
            } else null,
            modifier = Modifier.fillMaxWidth().height(56.dp)
        )
    }
}

/**
 * A small copy mark that sits next to a name or an id and fits the line it is on. It shows a tick
 * for a moment after the tap, so the tap is answered without a popup.
 */
@Composable
fun CopyChip(text: String?, size: Int = 13) {
    if (text.isNullOrBlank()) return
    val cb = LocalClipboardManager.current
    var done by remember(text) { mutableStateOf(false) }
    LaunchedEffect(done) {
        if (done) {
            kotlinx.coroutines.delay(1200)
            done = false
        }
    }
    Box(
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Palette.SurfaceHi)
            .clickable {
                cb.setText(AnnotatedString(text))
                done = true
            }
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Text(
            if (done) "✓" else "⧉",
            fontSize = size.sp,
            color = if (done) Palette.Mint else Palette.TextDim
        )
    }
}

@Composable
fun Avatar(name: String, index: Int, size: Int = 44, ring: Color? = null, url: String? = null) {
    val color = AvatarColors[Math.floorMod(index, AvatarColors.size)]
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.65f))))
            .then(if (ring != null) Modifier.border(3.dp, ring, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank() && url.startsWith("http")) {
            coil.compose.AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(size.dp).clip(CircleShape)
            )
            return@Box
        }
        Text(
            name.trim().take(1).ifBlank { "؟" },
            color = Palette.BgDeep,
            fontWeight = FontWeight.Black,
            fontSize = (size / 2.4).sp
        )
    }
}

@Composable
fun Pill(text: String, color: Color = Palette.Gold) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(text, color = color, style = MaterialTheme.typography.labelMedium) }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Palette.Surface)
            .padding(18.dp)
    ) { content() }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, color = Palette.Text, modifier = Modifier.padding(vertical = 6.dp))
}

/** A one-line notice. It clears itself after five seconds: nothing transient stays on screen. */
@Composable
fun ErrorBanner(message: String?, onExpire: (() -> Unit)? = null) {
    if (message == null) return
    LaunchedEffect(message) {
        if (onExpire != null) {
            kotlinx.coroutines.delay(5000)
            onExpire()
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Palette.Danger.copy(alpha = 0.16f)).padding(12.dp)
    ) { Text(message, color = Palette.Danger, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun TimerText(millis: Long, big: Boolean = true) {
    val secs = (millis / 1000).coerceAtLeast(0)
    val m = secs / 60
    val s = secs % 60
    Text(
        String.format("%d:%02d", m, s),
        style = if (big) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineMedium,
        color = if (secs <= 5) Palette.Danger else Palette.Gold,
        textAlign = TextAlign.Center
    )
}

@Composable
fun RowSpacer(h: Int = 12) { Box(Modifier.height(h.dp)) }

@Composable
fun ScoreRow(rank: Int, name: String, score: Int, isMe: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (isMe) Palette.SurfaceHi else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$rank", color = Palette.TextDim, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 10.dp))
            Avatar(name, rank, 34)
            Text(name, color = Palette.Text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp))
        }
        Text("$score", color = Palette.Gold, style = MaterialTheme.typography.titleLarge)
    }
}

/**
 * The one switch in the game. Anything that is simply open or closed is this: a track that slides
 * its knob, gold when it is on and grey when it is off, with the movement animated so the change is
 * visible rather than a jump. Nothing else in the app draws its own open/closed control.
 */
@Composable
fun ImposterSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val slide by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "switch-slide"
    )
    val track = lerp(Palette.TrackOff, Palette.Gold, slide)
    val knob = lerp(Palette.KnobOff, Palette.KnobOn, slide)
    Box(
        modifier = Modifier
            .size(width = 54.dp, height = 32.dp)
            .clip(RoundedCornerShape(50))
            .background(track)
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) { onChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .offset(x = (slide * 22).dp)
                .size(24.dp)
                .clip(RoundedCornerShape(50))
                .background(knob)
        )
    }
}

/** A label on one side and the switch on the other, for a row that turns something on or off. */
@Composable
fun SwitchRow(text: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
            if (subtitle != null) {
                RowSpacer(2)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
        }
        RowSpacer(12)
        ImposterSwitch(checked, onChange)
    }
}

/**
 * The one header for every screen that can go back. The arrow is pinned to the physical left and
 * points left, in both Arabic and English layouts, because it always means "one step back" - not
 * "first item in the row". The title sits in the middle and any action stays on the right.
 */
@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
    enabled: Boolean = true
) {
    // The row is RTL like the rest of the app, so the last child is the physical left edge: the
    // back arrow sits there, the title in the middle, and the action on the right.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { action?.invoke() }
        Text(
            title,
            style = titleStyle,
            color = Palette.Text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
        )
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(Palette.Surface)
                .clickable(enabled = enabled) { onBack() },
            contentAlignment = Alignment.Center
        ) { Text("\u2190", color = if (enabled) Palette.Text else Palette.TextDim, fontSize = 20.sp) }
    }
}

/** The back arrow on its own, for a header that carries more than a title. Always points left. */
@Composable
fun BackButton(onBack: () -> Unit, size: androidx.compose.ui.unit.Dp = 40.dp, fontSize: androidx.compose.ui.unit.TextUnit = 20.sp) {
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(12.dp))
            .background(Palette.Surface).clickable { onBack() },
        contentAlignment = Alignment.Center
    ) { Text("\u2190", color = Palette.Text, fontSize = fontSize) }
}
