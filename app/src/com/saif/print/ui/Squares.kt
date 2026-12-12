package com.saif.print.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos

/** Small squares whose corners slowly round into circles and slowly come back. */
@Composable
fun Squares(modifier: Modifier) {
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        var last = start
        while (true) {
            // About 30 frames a second: the motion is slow and the glass redraws with it.
            withFrameMillis {
                if (it - last >= 32) {
                    last = it
                    seconds = (it - start) / 1000f
                }
            }
        }
    }
    Canvas(modifier) {
        drawRect(Color(0xFF0B0E24))
        val gap = 5.dp.toPx()
        val columns = 9
        val side = (size.width - gap) / columns - gap
        if (side <= 0f) return@Canvas
        val rows = (size.height / (side + gap)).toInt() + 1
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                // A nine-second round, later along the diagonal, so it moves as a wave.
                val phase = seconds / 9f - (row + column) * 0.045f
                val round = 0.5f - 0.5f * cos(phase * 2f * PI.toFloat())
                val across = column / (columns - 1f)
                val down = row / (rows - 1f).coerceAtLeast(1f)
                val top = lerp(Color(0xFF3D7BFF), Color(0xFFB04CFF), across)
                val bottom = lerp(Color(0xFF00C2B8), Color(0xFFFF5C8A), across)
                drawRoundRect(
                    color = lerp(top, bottom, down).copy(alpha = 0.55f + 0.35f * round),
                    topLeft = Offset(gap + column * (side + gap), gap + row * (side + gap)),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(side * (0.08f + 0.42f * round))
                )
            }
        }
    }
}
