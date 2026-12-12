package com.mozian.imposter.ui

import androidx.compose.foundation.Image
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
fun IdentityRetryScreen(failure: ProfileFailure = ProfileFailure.Network,
                        onRetry: () -> Unit, onSignOut: () -> Unit) {
    val sessionGone = failure == ProfileFailure.Session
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
            if (sessionGone) "الجلسة خلصت" else "مش قادرين نحمّل حسابك",
            color = Palette.Text,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        RowSpacer(8)
        Text(
            if (sessionGone) "محتاج تدخل تاني عشان نرجّع حسابك وعلاماتك."
            else "النت واقع في اللحظة دي. جرّب تاني، أو سجّل خروج وادخل من جديد.",
            color = Palette.TextDim,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        RowSpacer(20)
        if (!sessionGone) PrimaryButton("جرّب تاني", color = Palette.Gold) { onRetry() }
        RowSpacer(8)
        GhostButton("تسجيل خروج") { onSignOut() }
    }
}
