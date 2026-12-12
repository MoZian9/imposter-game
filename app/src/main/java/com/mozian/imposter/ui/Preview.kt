package com.mozian.imposter.ui

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mozian.imposter.R

@Composable
fun SplashPreview() {
    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.logo_full),
            contentDescription = null,
            modifier = Modifier.fillMaxWidth(0.8f).aspectRatio(1f).clip(RoundedCornerShape(28.dp))
        )
        
    }
}

/**
 * Shown when the session on the phone could not be read even after the retries. It is the honest
 * alternative to opening on a blank name: the player either tries again or signs in properly, and
 * nothing on this screen claims to know who he is.
 */
@Composable
fun IdentityRetryScreen(onRetry: () -> Unit, onSignOut: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().navigationBarsPadding()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.logo_full),
            contentDescription = null,
            modifier = Modifier.fillMaxWidth(0.7f).aspectRatio(1f).clip(RoundedCornerShape(28.dp))
        )
        RowSpacer(22)
        Text(
            "مش قادرين نحمّل حسابك",
            color = Palette.Text,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        RowSpacer(8)
        Text(
            "النت واقع في اللحظة دي. جرّب تاني، أو سجّل خروج وادخل من جديد.",
            color = Palette.TextDim,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        RowSpacer(20)
        PrimaryButton("جرّب تاني", color = Palette.Gold) { onRetry() }
        RowSpacer(8)
        GhostButton("تسجيل خروج") { onSignOut() }
    }
}

/**
 * What a player two published releases behind sees when he tries to enter a room: his own screen,
 * in his own words, with the two versions named - not the generic update card that says nothing
 * about why he cannot join.
 */
@Composable
fun RoomVersionBlocked(latest: String?, minimum: String?, onUpdate: () -> Unit, onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Palette.BgDeep.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
                .padding(20.dp)
        ) {
            Text("نسختك قديمة", color = Palette.Gold, style = MaterialTheme.typography.headlineSmall)
            RowSpacer(10)
            Text(
                "عشان تدخل روم، لازم تكون على آخر نسخة أو اللي قبلها. نزّل التحديث وبعدها ادخل عادي.",
                color = Palette.Text, style = MaterialTheme.typography.bodyLarge
            )
            if (latest != null) {
                RowSpacer(8)
                Text(
                    "آخر نسخة: \u2068${latest}\u2069" + (minimum?.let { " · أقل نسخة مسموحة: \u2068${it}\u2069" } ?: ""),
                    color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium
                )
            }
            RowSpacer(16)
            PrimaryButton("حدّث اللعبة", color = Palette.Gold) { onUpdate() }
            RowSpacer(8)
            GhostButton("مش دلوقتي") { onClose() }
        }
    }
}
