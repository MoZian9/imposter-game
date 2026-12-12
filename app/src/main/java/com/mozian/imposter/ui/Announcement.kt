package com.mozian.imposter.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.data.Announcement
import kotlinx.coroutines.delay

/**
 * The broadcast as the player meets it: a card over whatever he is doing, for thirty seconds, with
 * a close button, and only once per message - the server records that he saw it.
 *
 * It waits while a round is running: covering the table mid-vote would cost him the round. It also
 * appears the moment a message arrives while the app is open, because the poll runs with the rest.
 */
@Composable
fun AnnouncementGate(app: AppState, static: Announcement? = null) {
    val a = static ?: app.pendingAnnouncement ?: return
    var seconds by remember(a.id) { mutableStateOf(AnnouncementClock.SECONDS) }
    val started = remember(a.id) { System.currentTimeMillis() }
    LaunchedEffect(a.id) {
        while (true) {
            val left = AnnouncementClock.left(System.currentTimeMillis() - started)
            seconds = left
            if (left <= 0) break
            delay(200)
        }
        if (static == null) app.dismissAnnouncement()
    }
    Box(
        Modifier.fillMaxSize().background(Palette.BgDeep.copy(alpha = 0.72f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("من صاحب اللعبة", color = Palette.Gold, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Palette.BgDeep)
                        .clickable { if (static == null) app.dismissAnnouncement() },
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = Palette.Text, fontSize = 15.sp) }
            }
            if (!a.title.isNullOrBlank()) {
                RowSpacer(10)
                Text(a.title, color = Palette.Text, style = MaterialTheme.typography.headlineSmall)
            }
            RowSpacer(10)
            Text("\u2068${a.body}\u2069", color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
            RowSpacer(14)
            Text(arabicNum(seconds), color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * The thirty seconds as arithmetic rather than as a loop counter: the card closes on the clock, so a
 * frame that arrives late or a paused app cannot stretch the wait. Tested on the JVM.
 */
object AnnouncementClock {
    const val SECONDS = 30
    fun left(elapsedMs: Long): Int = (SECONDS - (elapsedMs / 1000).toInt()).coerceAtLeast(0)
}
