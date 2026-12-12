package com.mozian.imposter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The verification mark: a small gold badge beside a name, put there by the owner, never switched
 * on by a player. Three shapes, all drawn here rather than shipped as images, so they stay sharp at
 * any size and wear the app's own gold.
 */
enum class VerifiedStyle { CircleCheck, MaskCheck, Seal, InstaSeal }

/** Which shape the game uses. One line to change if the owner picks another. */
val VerifiedStyleInUse: VerifiedStyle = VerifiedStyle.CircleCheck

@Composable
fun VerifiedBadge(style: VerifiedStyle = VerifiedStyleInUse, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        when (style) {
            VerifiedStyle.CircleCheck -> circleCheck()
            VerifiedStyle.MaskCheck -> maskCheck()
            VerifiedStyle.Seal -> seal()
            VerifiedStyle.InstaSeal -> instaSeal()
        }
    }
}

/** A dark tick, the one mark all three shapes share. */
private fun DrawScope.tick(color: Color, width: Float, inset: Float) {
    val w = size.width
    val p = Path().apply {
        moveTo(w * (0.26f + inset), w * 0.52f)
        lineTo(w * (0.44f + inset * 0.4f), w * (0.70f - inset * 0.4f))
        lineTo(w * (0.76f - inset), w * (0.33f + inset))
    }
    drawPath(p, color = color, style = Stroke(width = width, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** 1. A filled gold disc with a dark tick: the clearest of the three at a glance. */
private fun DrawScope.circleCheck() {
    drawCircle(Palette.Gold, radius = size.minDimension / 2f)
    tick(Palette.BgDeep, width = size.width * 0.16f, inset = 0f)
}

/**
 * 2. The game's own mask in gold, with the tick across it: closest to the identity, but the mask
 * has two holes and a brim, so at 14dp it turns into a smudge.
 */
private fun DrawScope.maskCheck() {
    val w = size.width
    val h = size.height
    // the brim
    drawRoundRect(
        color = Palette.Gold,
        topLeft = Offset(w * 0.05f, h * 0.20f),
        size = Size(w * 0.90f, h * 0.22f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.10f, w * 0.10f)
    )
    // the face, rounded at the bottom like the logo's mask
    val face = Path().apply {
        moveTo(w * 0.14f, h * 0.34f)
        lineTo(w * 0.86f, h * 0.34f)
        lineTo(w * 0.86f, h * 0.60f)
        quadraticBezierTo(w * 0.50f, h * 0.98f, w * 0.14f, h * 0.60f)
        close()
    }
    drawPath(face, color = Palette.Gold)
    // two eyes, punched out in the page colour
    drawCircle(Palette.BgDeep, radius = w * 0.11f, center = Offset(w * 0.34f, h * 0.52f))
    drawCircle(Palette.BgDeep, radius = w * 0.11f, center = Offset(w * 0.66f, h * 0.52f))
    // a small tick on the cheek, so the mark still says "checked"
    val p = Path().apply {
        moveTo(w * 0.44f, h * 0.72f)
        lineTo(w * 0.52f, h * 0.80f)
        lineTo(w * 0.68f, h * 0.62f)
    }
    drawPath(p, color = Palette.BgDeep, style = Stroke(width = w * 0.13f,
        cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/**
 * The owner's pick: the Instagram-style rosette. Twelve short, rounded teeth, one flat gold fill,
 * no ring, and a thick white tick. Teeth are counted down rather than up - at 14dp more than a
 * dozen turns the edge into a smudge, and reading at 14dp matters more than matching the shape
 * line for line.
 */
private fun DrawScope.instaSeal() {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = size.minDimension / 2f
    // twelve teeth at every size: the owner picked this shape as it renders at 14dp and asked
    // for the count to stay twelve rather than be thinned out for the smallest case
    val teeth = 12
    val bump = r * 0.17f
    // the teeth first, then the body over their inner halves: short and rounded, never spiky
    for (i in 0 until teeth) {
        val a = (2.0 * Math.PI / teeth) * i - Math.PI / 2.0
        drawCircle(
            color = Palette.Gold,
            radius = bump,
            center = Offset(c.x + (r * 0.85f * Math.cos(a)).toFloat(),
                c.y + (r * 0.85f * Math.sin(a)).toFloat())
        )
    }
    drawCircle(Palette.Gold, radius = r * 0.88f, center = c)
    // a thick white tick, about 55% of the badge across
    val w = size.width
    val p = Path().apply {
        moveTo(w * 0.30f, w * 0.52f)
        lineTo(w * 0.44f, w * 0.66f)
        lineTo(w * 0.71f, w * 0.37f)
    }
    drawPath(p, color = Color.White, style = Stroke(width = w * 0.14f,
        cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

/** 3. A wax-seal edge with a tick inside: the most formal, and the quietest at small sizes. */
private fun DrawScope.seal() {
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = size.minDimension / 2f
    // the scalloped edge: twelve small discs around the rim
    val bumps = 12
    for (i in 0 until bumps) {
        val a = (2.0 * Math.PI / bumps) * i
        drawCircle(
            color = Palette.Gold,
            radius = r * 0.20f,
            center = Offset(c.x + (r * 0.80f * Math.cos(a)).toFloat(),
                c.y + (r * 0.80f * Math.sin(a)).toFloat())
        )
    }
    drawCircle(Palette.Gold, radius = r * 0.80f, center = c)
    drawCircle(Palette.GoldDeep, radius = r * 0.62f, center = c)
    tick(Palette.BgDeep, width = size.width * 0.15f, inset = 0.04f)
}
