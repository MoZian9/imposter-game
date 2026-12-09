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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The owner's wordmark, drawn at its own aspect ratio, never stretched or recoloured. */
@Composable
fun Wordmark(widthDp: Int = 120, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(com.mozian.imposter.R.drawable.wordmark),
        contentDescription = "Imposter",
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier.width(widthDp.dp).aspectRatio(1214f / 661f)
    )
}

val AvatarColors = listOf(Palette.Magenta, Palette.Sky, Palette.Mint, Palette.Amber, Palette.Plum, Palette.Gold)

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, color: Color = Palette.Magenta, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Palette.BgDeep,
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
            Text("Zian", style = MaterialTheme.typography.titleLarge, color = Palette.Gold,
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
fun GhostButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, Palette.SurfaceHi, RoundedCornerShape(14.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.Text) }
}

@Composable
fun Field(value: String, onValueChange: (String) -> Unit, label: String, password: Boolean = false, keyboard: Int = 0) {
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
            visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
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
            modifier = Modifier.fillMaxWidth().height(56.dp)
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

@Composable
fun ErrorBanner(message: String?) {
    if (message != null) {
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(Palette.Danger.copy(alpha = 0.16f)).padding(12.dp)
        ) { Text(message, color = Palette.Danger, style = MaterialTheme.typography.bodyMedium) }
    }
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
