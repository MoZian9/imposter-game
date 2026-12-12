package com.mozian.imposter.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The coin itself. It is drawn from res/drawable/ic_coin, so the owner's own artwork
 * replaces the placeholder in one file and appears everywhere the coin is used.
 */
@Composable
fun CoinIcon(size: Int = 20, modifier: Modifier = Modifier) {
    // Three pieces of the owner's own art, one per size: the mask alone is the only one
    // that still reads at 24-32 px, the face carries 48 px up, and the full coin with its
    // lettering is for the big moments.
    val art = when {
        size < 48 -> R.drawable.ic_coin_inline
        size < 96 -> R.drawable.ic_coin_medium
        else -> R.drawable.ic_coin_full
    }
    Image(
        painter = painterResource(art),
        contentDescription = "Coin",
        modifier = modifier.size(size.dp)
    )
}

/**
 * The balance with its coin. Whenever the number moves, the coin bounces, the number
 * rolls to its new value, and a short +20 / -20 floats up and fades away.
 */
@Composable
fun CoinTicker(
    balance: Int,
    size: Int = 20,
    fontSize: TextUnit = TextUnit.Unspecified,
    color: Color = Palette.Gold
) {
    var prev by remember { mutableStateOf(balance) }
    var delta by remember { mutableStateOf(0) }
    val shown = remember { Animatable(balance.toFloat()) }
    val bounce = remember { Animatable(1f) }
    val rise = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }

    LaunchedEffect(balance) {
        if (balance == prev) {
            shown.snapTo(balance.toFloat())
            return@LaunchedEffect
        }
        delta = balance - prev
        prev = balance
        launch {
            shown.animateTo(balance.toFloat(), tween(700, easing = FastOutSlowInEasing))
        }
        launch {
            bounce.snapTo(1f)
            bounce.animateTo(1.45f, tween(130))
            bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        }
        launch {
            glow.snapTo(1f)
            glow.animateTo(0f, tween(950))
        }
        rise.snapTo(0f)
        rise.animateTo(1f, tween(1000, easing = LinearOutSlowInEasing))
    }

    Box(contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoinIcon(
                size = size,
                modifier = Modifier.graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                }
            )
            Spacer(Modifier.width(6.dp))
            Text(
                arabicNum(shown.value.roundToInt()),
                style = MaterialTheme.typography.titleMedium,
                fontSize = fontSize,
                color = color,
                fontWeight = FontWeight.Black
            )
        }
        if (glow.value > 0f && delta != 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = -rise.value * 34.dp.toPx()
                        alpha = glow.value
                        val grow = 0.9f + 0.25f * (1f - glow.value)
                        scaleX = grow
                        scaleY = grow
                    }
            ) {
                CoinIcon(16)
                Spacer(Modifier.width(3.dp))
                Text(
                    if (delta > 0) "+" + arabicNum(delta) else "-" + arabicNum(-delta),
                    color = if (delta > 0) Palette.Mint else Palette.Danger,
                    fontWeight = FontWeight.Black,
                    fontSize = 13.sp
                )
            }
        }
    }
}

/** The balance as a chip, used in the headers. Tapping it opens the friends screen. */
@Composable
fun CoinPill(balance: Int, onClick: (() -> Unit)? = null) {
    val base = Modifier.clip(RoundedCornerShape(50)).background(Palette.Gold.copy(alpha = 0.16f))
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .padding(horizontal = 12.dp, vertical = 6.dp)
    Box(base) { CoinTicker(balance, size = 16, fontSize = 14.sp) }
}
