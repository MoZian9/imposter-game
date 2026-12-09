package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** His own page: the picture, the name, the id other players search for, and the Coins. */
@Composable
fun ProfileScreen(app: AppState) {
    LaunchedEffect(Unit) { if (app.myPlayerId.isBlank()) app.refreshProfile() }

    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Palette.Surface).clickable { app.backToHome() },
                contentAlignment = Alignment.Center
            ) { Text("→", fontSize = 20.sp, color = Palette.Text) }
            Text("ملفي", style = MaterialTheme.typography.headlineMedium, color = Palette.Text,
                modifier = Modifier.padding(start = 12.dp))
        }

        RowSpacer(28)

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(app.name.ifBlank { "؟" }, 0, size = 96, ring = Palette.Gold, url = app.avatar)
            RowSpacer(14)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.name.ifBlank { "لاعب" }, style = MaterialTheme.typography.headlineLarge, color = Palette.Text)
                Spacer(Modifier.width(8.dp))
                CopyChip(app.name, size = 15)
            }
            RowSpacer(6)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.myPlayerId.ifBlank { "…" },
                    style = MaterialTheme.typography.titleLarge,
                    color = Palette.Gold,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.width(8.dp))
                CopyChip(app.myPlayerId, size = 15)
            }
            RowSpacer(12)
            CoinPill(app.balance)
        }

        RowSpacer(28)
        PrimaryButton("عدّل الاسم والصورة", color = Palette.Gold) { app.clearError(); app.screen = Screen.Settings }
        RowSpacer(10)
        GhostButton("الأصدقاء") { app.openFriends() }
        RowSpacer(10)
        GhostButton("خروج من الحساب") { app.signOut() }
        RowSpacer(20)
        CreditLine()
    }
}
