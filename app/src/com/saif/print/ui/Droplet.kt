package com.saif.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.shapes.Rectangle
import com.saif.print.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sin

/** A drop of water: its edge bends what is behind it, and it sloshes when touched. */
private const val WATER = """
uniform shader content;
uniform float2 size;
uniform float time;
uniform float energy;
uniform float2 touch;

float edge(float2 p) {
    float2 v = p - float2(size.x * 0.5, size.y * 0.56);
    float a = atan(v.y, v.x + 0.0001);
    float r = min(size.x, size.y) * 0.34;
    float tip = pow(max(0.0, -sin(a)), 12.0);
    float calm = 0.012 * sin(3.0 * a + time * 1.6);
    float slosh = 0.085 * sin(3.0 * a + time * 9.0) + 0.055 * sin(5.0 * a - time * 13.0) + 0.035 * sin(2.0 * a + time * 6.0);
    return length(v) - r * (1.0 + 0.30 * tip + calm + energy * slosh);
}

half4 main(float2 coord) {
    float d = edge(coord);
    if (d > 1.0) return half4(0.0);
    float r = min(size.x, size.y) * 0.34;
    float2 c = float2(size.x * 0.5, size.y * 0.56);
    float2 n = normalize(float2(edge(coord + float2(1.0, 0.0)) - edge(coord - float2(1.0, 0.0)),
                                edge(coord + float2(0.0, 1.0)) - edge(coord - float2(0.0, 1.0))) + 0.00001);
    float depth = clamp(-d / (r * 0.55), 0.0, 1.0);
    float bend = (1.0 - depth) * (1.0 - depth);
    float away = length(coord - touch);
    float ripple = energy * sin(away * 25.0 / r - time * 14.0) * exp(-away / r);
    float2 q = c + (coord - c) * 0.88 - n * bend * r * 0.5 + (coord - touch) / (away + 1.0) * ripple * r * 0.075;
    half3 color = content.eval(q).rgb;
    color = mix(color, half3(0.45, 0.70, 1.0), 0.12 + 0.10 * bend);
    float light = dot(n, float2(-0.6, -0.8));
    float rim = smoothstep(r * 0.11, 0.0, -d);
    color += rim * (0.12 + 0.55 * max(light, 0.0) + 0.30 * max(-light, 0.0));
    float spot = smoothstep(r * 0.24, 0.0, length((coord - c - float2(-r * 0.42, -r * 0.46)) * float2(1.0, 1.5)));
    color += spot * 0.5;
    color += 0.10 * max(ripple, 0.0);
    float mask = clamp(0.5 - d, 0.0, 1.0);
    return half4(min(color, half3(1.0)) * mask, mask);
}"""

@Composable
fun Droplet(backdrop: Backdrop, onTap: () -> Unit) {
    val liquid = LocalLiquid.current
    val scope = rememberCoroutineScope()
    val energy = remember { Animatable(0f) }
    var time by remember { mutableFloatStateOf(0f) }
    var touch by remember { mutableStateOf(Offset.Zero) }
    var moved by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { time = (it - start) % 600_000 / 1000f }
    }
    fun slosh() {
        scope.launch {
            energy.snapTo(1f)
            energy.animateTo(0f, tween(2200, easing = LinearOutSlowInEasing))
        }
    }

    Box(
        Modifier
            .zIndex(1f)
            // Absolute: in a right-to-left screen a plain offset mirrors the drag.
            .absoluteOffset { IntOffset(moved.x.roundToInt(), moved.y.roundToInt()) }
            .size(220.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    touch = down.position
                    slosh()
                    var travel = 0f
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (travel < viewConfiguration.touchSlop) onTap()
                            break
                        }
                        val step = change.positionChange()
                        travel += step.getDistance()
                        moved += step
                        touch = change.position
                        change.consume()
                        if (step != Offset.Zero) slosh()
                    }
                }
            }
            .semantics {
                contentDescription = "قطرة الأوامر السريعة"
                onClick { onTap(); true }
            }
            .then(
                if (liquid && isRuntimeShaderSupported()) {
                    Modifier.drawPlainBackdrop(
                        backdrop = backdrop,
                        shape = { Rectangle },
                        effects = {
                            colorControls(brightness = -0.04f, saturation = 1.5f)
                            blur(1.5f.dp.toPx())
                            runtimeShaderEffect("Water", WATER, "content") {
                                setFloatUniform("size", size.width, size.height)
                                setFloatUniform("time", time)
                                setFloatUniform("energy", energy.value)
                                setFloatUniform("touch", touch.x, touch.y)
                            }
                        }
                    )
                } else {
                    // Before Android 13 there are no shaders: a plain translucent drop.
                    Modifier.drawBehind {
                        val r = size.minDimension * 0.34f * (1f + 0.06f * energy.value * sin(time * 12f))
                        val x = size.width / 2f
                        val y = size.height * 0.56f
                        val drop = Path().apply {
                            moveTo(x, y - r * 1.3f)
                            cubicTo(x + r * 0.45f, y - r * 1.0f, x + r, y - r * 0.6f, x + r, y)
                            cubicTo(x + r, y + r * 1.33f, x - r, y + r * 1.33f, x - r, y)
                            cubicTo(x - r, y - r * 0.6f, x - r * 0.45f, y - r * 1.0f, x, y - r * 1.3f)
                        }
                        drawPath(drop, Color(0x804C8DFF))
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painterResource(R.drawable.ic_saif), null,
            Modifier
                .offset { IntOffset((energy.value * 4.dp.toPx() * sin(time * 9f)).roundToInt(), 14.dp.roundToPx()) }
                .width(124.dp)
        )
    }
}
