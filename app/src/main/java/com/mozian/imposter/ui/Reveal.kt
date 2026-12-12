package com.mozian.imposter.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * A word that shows itself for a few seconds: the status word and the full friend name are drawn
 * as their own layer above the game, hugging the words, and never clipped by the row that owns them.
 */
data class Reveal(
    val text: String,
    val color: Color,
    val anchor: Rect,
    val key: Long,
    /** True puts the word beside the tapped element instead of above it. */
    val beside: Boolean = false
)

object RevealState {
    var current by mutableStateOf<Reveal?>(null)
        private set
    private var counter = 0L

    /**
     * [anchor] is the tapped element's box in window coordinates; Rect.Zero centres the chip.
     * [beside] puts the word next to the element, level with it, instead of above it.
     */
    fun show(text: String, color: Color, anchor: Rect = Rect.Zero, beside: Boolean = false) {
        counter += 1
        current = Reveal(text, color, anchor, counter, beside)
    }

    fun clear(key: Long) {
        if (current?.key == key) current = null
    }
}

private val ChipShape = RoundedCornerShape(12.dp)

/** The same chip, drawn straight from a word and a colour: only a still capture uses this. */
@Composable
fun RevealChipPreview(text: String, color: Color) = RevealChip(Reveal(text, color, Rect.Zero, 0L))

@Composable
private fun RevealChip(r: Reveal) {
    Box(
        Modifier.wrapContentSize().clip(ChipShape)
            .background(Palette.BgDeep.copy(alpha = 0.80f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            r.text, style = MaterialTheme.typography.labelMedium, color = r.color,
            fontSize = 12.sp, maxLines = 1, softWrap = false
        )
    }
}

/**
 * Sits at the top of the screen's Box: whatever is below it can never cover or clip the word.
 * [static] renders the chip in its resting state with no fade, so a still capture can show it.
 */
@Composable
fun RevealLayer(static: Boolean = false) {
    val live = RevealState.current
    var last by remember { mutableStateOf<Reveal?>(null) }
    LaunchedEffect(live?.key) {
        val shown = live ?: return@LaunchedEffect
        last = shown
        delay(3000)
        RevealState.clear(shown.key)
    }
    val shown = live ?: last
    val density = LocalDensity.current
    var rootTop by remember { mutableStateOf(0f) }

    Box(Modifier.fillMaxSize().onGloballyPositioned { rootTop = it.boundsInWindow().top }) {
        val body: @Composable () -> Unit = {
            val r = shown
            if (r != null) {
                Layout(content = { RevealChip(r) }, modifier = Modifier.fillMaxSize()) { measurable, constraints ->
                    val placeable = measurable.first().measure(Constraints())
                    val width = constraints.maxWidth
                    val height = constraints.maxHeight
                    val gap = with(density) { 6.dp.toPx() }
                    val maxX = (width - placeable.width - gap.toInt()).coerceAtLeast(0)
                    // Beside: level with the element, on its inward side. Above: centred over it.
                    // Both are clamped so the word can never leave the screen.
                    val x = if (r.anchor == Rect.Zero) {
                        (width - placeable.width) / 2
                    } else if (r.beside) {
                        (r.anchor.right + gap).toInt().coerceIn(gap.toInt(), maxX)
                    } else {
                        (r.anchor.center.x - placeable.width / 2f).toInt().coerceIn(gap.toInt(), maxX)
                    }
                    var y = if (r.anchor == Rect.Zero) {
                        (height * 0.42f).toInt()
                    } else if (r.beside) {
                        (r.anchor.center.y - rootTop - placeable.height / 2f).toInt()
                    } else {
                        (r.anchor.top - rootTop - placeable.height - gap).toInt()
                    }
                    if (y < gap.toInt()) y = (r.anchor.bottom - rootTop + gap).toInt()
                    // place, not placeRelative: these are real window coordinates, and mirroring
                    // them again inside the Arabic layout would throw the word to the other side.
                    layout(width, height) { placeable.place(x, y) }
                }
            }
        }
        if (static) {
            if (live != null || shown != null) body()
        } else {
            AnimatedVisibility(
                visible = live != null && shown != null,
                enter = fadeIn(tween(140)), exit = fadeOut(tween(420)),
                modifier = Modifier.fillMaxSize()
            ) { body() }
        }
    }
}
