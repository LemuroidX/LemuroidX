package com.swordfish.lemuroid.app.mobile.feature.walker

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.max

@Composable
internal fun WalkerShell(
    portrait: Portrait?,
    walking: Boolean,
    display: String,
    icon: Readout,
    previous: String,
    action: String,
    next: String,
    enabled: Boolean,
    move: (Int) -> Unit,
    press: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val width = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            drawContext.canvas.nativeCanvas.design(size.width, 1000f) { housing() }
        }
        WalkerLcd(
            Modifier.offset(width * .185f, width * .198f).size(width * .63f, width * .429f),
            portrait,
            walking,
            display,
            icon,
        )
        listOf(previous, action, next).forEachIndexed { index, description ->
            val center = index == 1
            val diameter = max(if (center) .201f else .164f, 48f / width.value)
            val x = .5f + (index - 1) * .215f
            val y = if (center) .79f else .757f
            val touch = remember { MutableInteractionSource() }
            val down by touch.collectIsPressedAsState()
            val depth by animateFloatAsState(if (down) 1f else 0f, label = "Key travel")
            Canvas(
                Modifier
                    .offset(width * (x - diameter / 2), width * (y - diameter / 2))
                    .size(width * diameter)
                    .semantics { contentDescription = description }
                    .clickable(
                        enabled = if (center) enabled else description.isNotEmpty(),
                        interactionSource = touch,
                        indication = null,
                        role = Role.Button,
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (center) press() else move(index - 1)
                    },
            ) {
                drawContext.canvas.nativeCanvas.design(size.width, 200f) { key(index, depth) }
            }
        }
    }
}

private inline fun Canvas.design(
    width: Float,
    units: Float,
    draw: Canvas.() -> Unit,
) {
    save()
    scale(width / units, width / units)
    draw()
    restore()
}

private fun Paint.tone(color: Long): Paint {
    shader = null
    this.color = color.toInt()
    return this
}

private fun Paint.glaze(value: Shader): Paint {
    color = -1
    shader = value
    return this
}

private fun vertical(
    y0: Float,
    y1: Float,
    vararg colors: Long,
) = LinearGradient(0f, y0, 0f, y1, colors.map(Long::toInt).toIntArray(), null, Shader.TileMode.CLAMP)

private fun radial(
    x: Float,
    y: Float,
    r: Float,
    vararg colors: Long,
) = RadialGradient(x, y, r, colors.map(Long::toInt).toIntArray(), null, Shader.TileMode.CLAMP)

private fun Canvas.housing() {
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    // Molded lip and the narrow gap between the two halves.
    drawCircle(500f, 515f, 479f, p.glaze(vertical(18f, 1000f, 0xFF214E5B, 0xFF395867, 0xFF223843)))
    drawCircle(500f, 505f, 481f, p.tone(0xFF171617))
    save()
    clipPath(Path().apply { addCircle(500f, 494f, 481f, Path.Direction.CW) })
    drawPaint(p.glaze(radial(357f, 220f, 730f, 0xFF5AB4BB, 0xFF367F93, 0xFF265568, 0xFF172D40)))
    drawRect(0f, 490f, 1000f, 1000f, p.glaze(radial(407f, 547f, 565f, 0xFFFFFFFF, 0xFFF8F7F5, 0xFFE3E3E4, 0xFF9FA3AB)))
    drawRect(0f, 462f, 1000f, 529f, p.glaze(vertical(462f, 529f, 0xFF383539, 0xFF17171A, 0xFF0A0B0E, 0xFF222329)))
    drawRect(0f, 528f, 1000f, 532f, p.tone(0x55312B2D))
    // Falloff at the rim, then reflected light along the top-left edge.
    val edge =
        RadialGradient(
            500f,
            494f,
            482f,
            intArrayOf(0, 0, 0x130B0506, 0x380C090B, 0x08FFFFFF, 0x50000000),
            floatArrayOf(0f, .74f, .884f, .964f, .991f, 1f),
            Shader.TileMode.CLAMP,
        )
    drawPaint(p.glaze(edge))
    drawCircle(500f, 494f, 480f, p.glaze(radial(250f, 50f, 433f, 0x50FFFDF4, 0x12FFF7F7, 0x00FFFFFF)))
    val gloss =
        Path().apply {
            moveTo(86f, 329f)
            cubicTo(122f, 191f, 298f, 47f, 489f, 48f)
            cubicTo(328f, 70f, 167f, 177f, 86f, 329f)
        }
    drawPath(
        gloss,
        p.glaze(
            LinearGradient(
                81f,
                294f,
                403f,
                45f,
                intArrayOf(0x00FFFFFF, 0xAAFFFFFF.toInt(), 0x36FFFFFF, 0x00FFFFFF),
                null,
                Shader.TileMode.CLAMP,
            ),
        ),
    )
    val sparkle =
        Path().apply {
            moveTo(132f, 236f)
            quadTo(163f, 181f, 214f, 151f)
            quadTo(152f, 216f, 132f, 236f)
        }
    drawPath(sparkle, p.tone(0x90FFFFFF))
    val glint =
        Path().apply {
            moveTo(773f, 132f)
            cubicTo(900f, 209f, 951f, 340f, 944f, 440f)
            quadTo(918f, 258f, 773f, 132f)
        }
    drawPath(glint, p.glaze(vertical(132f, 435f, 0x00FFFFFF, 0x47FFFFFF, 0x00FFFFFF)))
    val reflection =
        Path().apply {
            moveTo(118f, 684f)
            cubicTo(229f, 910f, 569f, 1017f, 839f, 754f)
            cubicTo(639f, 1005f, 289f, 995f, 118f, 684f)
        }
    drawPath(reflection, p.glaze(vertical(704f, 943f, 0x00FFFFFF, 0x90FFFFFF, 0x11FFFFFF)))
    restore()
    // Cutout, bevel and gasket around the LCD.
    drawRoundRect(161f, 175f, 839f, 653f, 51f, 51f, p.glaze(vertical(175f, 650f, 0xFF7D0908, 0xFF272328, 0xFFFFFFFF)))
    drawRoundRect(164f, 177f, 836f, 648f, 48f, 48f, p.glaze(vertical(177f, 648f, 0xFF302528, 0xFF0E0D0E, 0xFF29292B)))
    drawRoundRect(173f, 186f, 827f, 639f, 40f, 40f, p.tone(0xFF090C0B))
}

private fun Canvas.key(
    index: Int,
    pressed: Float,
) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    drawCircle(100f, 101f, 98f, p.glaze(vertical(6f, 196f, 0xFFA5A4A4, 0xFFF9F9FA, 0xFFFFFFFF)))
    drawCircle(100f, 101f, 91f, p.glaze(vertical(11f, 187f, 0xFF737476, 0xFF464649)))
    drawCircle(100f, 105f, 89f, p.glaze(vertical(2f, 185f, 0xFFE0DFDD, 0xFFB2B2B2, 0xFF78787A)))
    save()
    translate(0f, pressed * 8f)
    drawCircle(99f, 94f, 86f, p.glaze(radial(72f, 46f, 147f, 0xFFFFFFFF, 0xFFF3F3F4, 0xFFE1E0E0, 0xFFABAEB2)))
    drawCircle(99f, 94f, 83f, p.glaze(vertical(16f, 166f, 0x88FFFFFF, 0x00FFFFFF, 0x3FFFFFFF)))
    p.style = Paint.Style.STROKE
    p.strokeWidth = 4f
    p.strokeCap = Paint.Cap.ROUND
    drawArc(RectF(19f, 14f, 179f, 175f), 214f, 61f, false, p.tone(0xAAFFFFFF))
    if (index == 1) {
        p.strokeWidth = 7f
        drawCircle(99f, 96f, 19f, p.tone(0xEEFFFFFF))
        drawCircle(99f, 93f, 19f, p.tone(0xFF85878B))
    } else {
        val sign = if (index == 0) -1f else 1f
        val arrow =
            Path().apply {
                moveTo(100f + 19f * sign, 93f)
                lineTo(100f - 12f * sign, 70f)
                lineTo(100f - 12f * sign, 116f)
                close()
            }
        p.style = Paint.Style.FILL
        drawPath(arrow, p.tone(0xFF797C81))
    }
    restore()
}
