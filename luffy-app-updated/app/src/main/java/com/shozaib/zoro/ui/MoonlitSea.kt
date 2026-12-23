package com.shozaib.zoro.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Animated night sea with a moonlight reflection, drawn in code. */
@Composable
fun MoonlitSea(modifier: Modifier = Modifier) {
    val phase = rememberInfiniteTransition(label = "sea").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "wave",
    )
    Canvas(modifier.fillMaxSize()) {
        val p = phase.value
        val w = size.width
        val h = size.height
        drawRect(
            Brush.verticalGradient(
                listOf(Color(0xFF3B5266), Color(0xFF243648), Color(0xFF101C29), Color(0xFF060A12)),
            ),
        )
        // Moon glow on the horizon
        val glow = Offset(w * 0.68f, h * 0.10f)
        drawCircle(
            Brush.radialGradient(listOf(Color(0x66DCEBFF), Color.Transparent), center = glow, radius = w * 0.55f),
            radius = w * 0.55f,
            center = glow,
        )
        val rows = 46
        val top = h * 0.12f
        for (i in 0 until rows) {
            val d = i / (rows - 1f) // 0 = far, 1 = near
            val y = top + (h - top) * d * d + sin(p + i * 0.9f) * (1f + 5f * d)
            // Dark swells
            for (k in 0..3) {
                val x = w * ((k * 0.31f + i * 0.173f) % 1.2f - 0.1f) + sin(p + i + k) * 18f * d
                val len = w * (0.05f + 0.14f * d)
                drawLine(
                    Color(0xFF7FA0B8).copy(alpha = 0.10f + 0.06f * d),
                    Offset(x, y), Offset(x + len, y),
                    strokeWidth = 1f + 4f * d, cap = StrokeCap.Round,
                )
            }
            // Shimmering moonlight path
            for (k in 0..4) {
                val twinkle = abs(sin(p * (1 + (i + k) % 3) + i * 1.7f + k * 2.3f))
                val spread = w * (0.04f + 0.26f * d)
                val x = w * 0.68f + sin(i * 12.9f + k * 4.1f) * spread + sin(p + i * 0.5f) * 8f
                val len = w * (0.012f + 0.045f * d) * twinkle
                drawLine(
                    Color(0xFFE6F2FF).copy(alpha = (0.65f - 0.40f * d) * twinkle),
                    Offset(x - len / 2, y), Offset(x + len / 2, y),
                    strokeWidth = 1.5f + 3f * d, cap = StrokeCap.Round,
                )
            }
        }
        // Soft shade so text stays readable
        drawRect(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x22000000), Color(0x99000000))))
    }
}
