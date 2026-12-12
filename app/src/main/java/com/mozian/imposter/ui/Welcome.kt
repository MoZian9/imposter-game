package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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

/**
 * A one-time welcome that sits over the home screen. It carries its own lifetime: the line under the
 * message counts the seconds down and the gold bar shortens with it, and the ✕ closes it early.
 * Nothing underneath changes, and it never blocks a player who taps past it.
 */
@Composable
fun WelcomeNotice(text: String, secondsLeft: Int, totalSeconds: Int = 60, close: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🎁", fontSize = 30.sp)
                Box(Modifier.weight(1f))
                Box(
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(12.dp))
                        .background(Palette.Surface).clickable { close() },
                    contentAlignment = Alignment.Center
                ) { Text("✕", fontSize = 15.sp, color = Palette.TextDim) }
            }
            RowSpacer(14)
            Text(
                text,
                style = MaterialTheme.typography.headlineSmall,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.Gold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            RowSpacer(16)
            // the minute, counted down and drawn
            Box(
                Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Palette.BgDeep)
            ) {
                Box(
                    Modifier.fillMaxWidth(
                        (secondsLeft.coerceIn(0, totalSeconds).toFloat() / totalSeconds.coerceAtLeast(1))
                    ).height(6.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Palette.Gold)
                )
            }
            RowSpacer(8)
            Text(
                "بيقفل لوحده بعد ${secondsText(secondsLeft)}",
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextDim,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}
