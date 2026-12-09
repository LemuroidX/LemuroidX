package com.swordfish.lemuroid.app.mobile.feature.walker

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.delay
import kotlin.math.abs

internal enum class Readout { BOX, STEPS, XP, LEVEL }

private const val W = 112
private const val H = 76
private val ink = intArrayOf(0xFFC4CBAB.toInt(), 0xFF929D81.toInt(), 0xFF555F4C.toInt(), 0xFF20291F.toInt())

@Composable
internal fun WalkerLcd(
    modifier: Modifier,
    portrait: Portrait?,
    walking: Boolean,
    display: String,
    icon: Readout,
) {
    var frame by remember { mutableIntStateOf(0) }
    val panel = remember { LcdPanel() }
    LaunchedEffect(walking) {
        frame = 0
        if (walking) {
            while (true) {
                delay(290)
                frame = (frame + 1) % (W * 6)
            }
        }
    }
    Canvas(modifier.clip(RoundedCornerShape(7))) {
        val canvas = drawContext.canvas.nativeCanvas
        val image = panel.render(portrait, display, icon, frame)
        val w = size.width
        val h = size.height
        val p = Paint()
        p.isFilterBitmap = false
        canvas.drawBitmap(image, null, RectF(0f, 0f, w, h), p)
        p.color = 0x0D162613
        p.strokeWidth = .75f
        for (i in 1 until W) canvas.drawLine(w * i / W, 0f, w * i / W, h, p)
        for (i in 1 until H) canvas.drawLine(0f, h * i / H, w, h * i / H, p)
        // A shallow shadow from the recessed glass and the diagonal reflection of the lens.
        p.color = -1
        p.shader =
            LinearGradient(
                0f,
                0f,
                0f,
                h,
                intArrayOf(0x660C170B, 0x100C170B, 0, 0x02000000, 0x21101F0D),
                floatArrayOf(0f, .055f, .16f, .94f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader =
            LinearGradient(
                0f,
                0f,
                w,
                h * .78f,
                intArrayOf(0x26FFFFFF, 0x17FFFFFF, 0x02FFFFFF, 0x0C000000),
                floatArrayOf(0f, .398f, .4f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 0f, w, h, p)
    }
}

private class LcdPanel {
    private val pixels = IntArray(W * H)
    private val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)

    fun render(
        portrait: Portrait?,
        display: String,
        icon: Readout,
        frame: Int,
    ): Bitmap {
        pixels.fill(ink[0])
        // A little countryside drawn in the LCD's own pixel coordinates.
        cloud(7 + frame / 6 % W, 12)
        cloud(84 + frame / 6 % W, 7)
        for (x in 0 until W) {
            val ridge = 40 - abs((x + frame / 3 + 7) % 28 - 14) / 2
            dot(x, ridge, 1)
            if (x % 2 == 0) dot(x, ridge + 2, 1)
            dot(x, 55, 3)
            if ((x + frame) % 7 <= 1) dot(x, 57, 2)
        }
        for (x in listOf(5, 17, 93, 105)) tree(x, if (x == 17 || x == 93) 45 else 49)
        for (i in 0..9) {
            val x = (i * 11 + frame) % W
            stamp(x, 50 + i % 2, intArrayOf(1, 9, 5, 2), 4, 2)
        }
        if (portrait != null) {
            val startX = (W - portrait.size) / 2
            val yBottom = portrait.shades.indexOfLast { it.toInt() != 0 } / portrait.size
            val startY = (53 - yBottom - (frame % 2) * 2).coerceAtLeast(0)
            // The sky and path stop behind the portrait. No resampling or smoothing of cartridge pixels.
            for (y in 0 until portrait.size) {
                val row = y * portrait.size
                var left = 0
                var right = portrait.size - 1
                while (left <= right && portrait.shades[row + left].toInt() == 0) left++
                while (right >= left && portrait.shades[row + right].toInt() == 0) right--
                for (x in left..right) dot(startX + x, startY + y, portrait.shades[row + x].toInt())
            }
        } else {
            // Trail marker on the empty box screen.
            rect(53, 28, 5, 25, 3)
            rect(54, 28, 2, 24, 1)
            rect(39, 22, 30, 16, 3)
            rect(41, 24, 27, 12, 0)
            for (i in 0..6) rect(69 + i, 23 + i, 1, 14 - i * 2, 3)
            for (i in 0..4) rect(68 + i, 25 + i, 1, 10 - i * 2, 0)
            for (i in 0..2) rect(46 + 7 * i, 29, 3, 3, 3)
        }
        when (icon) {
            Readout.STEPS -> {
                stamp(8, 62, intArrayOf(6, 15, 15, 15, 7, 0, 3, 3), 4, 3)
                stamp(15, 59, intArrayOf(6, 15, 15, 15, 14, 0, 12, 12), 4, 3)
            }
            Readout.BOX -> {
                rect(7, 60, 16, 11, 3)
                rect(9, 62, 12, 7, 0)
                rect(12, 71, 6, 2, 3)
                rect(9, 73, 12, 1, 3)
                rect(11, 64, 2, 2, 2)
                rect(15, 64, 4, 2, 2)
            }
            Readout.XP -> {
                glyph('X', 5, 60)
                glyph('P', 17, 60)
            }
            Readout.LEVEL -> {
                glyph('L', 5, 60)
                glyph('V', 17, 60)
            }
        }
        val text = display.takeLast(7)
        text.forEachIndexed { i, value -> glyph(value, 107 - text.length * 11 + i * 11, 60) }
        bitmap.setPixels(pixels, 0, W, 0, 0, W, H)
        return bitmap
    }

    private fun dot(
        x: Int,
        y: Int,
        shade: Int,
    ) {
        if (x in 0 until W && y in 0 until H) pixels[x + y * W] = ink[shade]
    }

    private fun rect(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        shade: Int,
    ) {
        for (dy in 0 until h) for (dx in 0 until w) dot(x + dx, y + dy, shade)
    }

    private fun stamp(
        x: Int,
        y: Int,
        rows: IntArray,
        width: Int,
        shade: Int,
    ) {
        rows.forEachIndexed { dy, row ->
            for (dx in 0 until width) if (row and (1 shl (width - dx - 1)) != 0) dot(x + dx, y + dy, shade)
        }
    }

    private fun cloud(
        x: Int,
        y: Int,
    ) {
        for (start in listOf(x % W, x % W - W)) {
            stamp(start, y, intArrayOf(0x03C0, 0x0420, 0x1820, 0x201C, 0x4002, 0x7FFE), 15, 1)
        }
    }

    private fun tree(
        x: Int,
        bottom: Int,
    ) {
        rect(x - 1, bottom - 6, 3, 7, 2)
        for (i in 0..14) {
            val radius = (i / 2).coerceAtMost(6)
            val y = bottom - 20 + i
            rect(x - radius, y, radius * 2 + 1, 1, 1)
            dot(x - radius, y, 2)
            dot(x + radius, y, 2)
            if (i > 6 && i % 4 == 0) for (k in -radius..radius step 2) dot(x + k, y, 2)
        }
        rect(x - 5, bottom - 5, 11, 1, 2)
    }

    private fun glyph(
        c: Char,
        x: Int,
        y: Int,
    ) {
        val rows = glyphs[c] ?: return
        for (dy in rows.indices) for (dx in 0..3) {
            if ((rows[dy].digitToInt(16) and (8 shr dx)) != 0) rect(x + 2 * dx, y + dy * 2, 2, 2, 3)
        }
    }

    private val glyphs =
        mapOf(
            '0' to "6999996",
            '1' to "2622227",
            '2' to "691248F",
            '3' to "E11611E",
            '4' to "1359F11",
            '5' to "F88E11E",
            '6' to "688E996",
            '7' to "F112444",
            '8' to "6996996",
            '9' to "6997116",
            '/' to "1122448",
            '-' to "000F000",
            'X' to "9996999",
            'P' to "E99E888",
            'L' to "888888F",
            'V' to "9999996",
        )
}
