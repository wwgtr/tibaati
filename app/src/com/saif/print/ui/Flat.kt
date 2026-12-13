package com.saif.print.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import com.kyant.backdrop.catalog.components.LiquidSlider
import com.kyant.backdrop.catalog.components.LiquidToggle
import com.kyant.shapes.Capsule

/** Whether the liquid glass is drawn. Without it every surface is plain, which is also lighter to scroll. */
val LocalLiquid = compositionLocalOf { true }

/** What stands in for glass. */
val Solid = Color(0xF01A1F38)

@Composable
fun AppButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    content: @Composable RowScope.() -> Unit
) {
    if (LocalLiquid.current) {
        LiquidButton(onClick, backdrop, modifier, tint = tint, surfaceColor = surfaceColor, content = content)
    } else {
        Row(
            modifier
                .clip(Capsule())
                .background(if (tint != Color.Unspecified) tint else Solid)
                .clickable(onClick = onClick)
                .height(48.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
fun AppToggle(selected: () -> Boolean, onSelect: (Boolean) -> Unit, backdrop: Backdrop) {
    if (LocalLiquid.current) {
        LiquidToggle(selected, onSelect, backdrop)
        return
    }
    val on = selected()
    val track by animateColorAsState(if (on) Color(0xFF30D158) else Color(0x5C787880), label = "track")
    val x by animateDpAsState(if (on) 26.dp else 2.dp, label = "knob")
    Box(
        Modifier
            .size(52.dp, 28.dp)
            .clip(Capsule())
            .background(track)
            .clickable { onSelect(!on) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.offset(x = x).size(24.dp).background(Color.White, Capsule()))
    }
}

@Composable
fun AppSlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    backdrop: Backdrop
) {
    if (LocalLiquid.current) {
        LiquidSlider(value, onValueChange, range, 0.01f, backdrop)
        return
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val change by rememberUpdatedState(onValueChange)
    fun at(x: Float, width: Int): Float {
        val f = (x / width).coerceIn(0f, 1f)
        return range.start + (range.endInclusive - range.start) * (if (rtl) 1f - f else f)
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(range, rtl) { detectTapGestures { change(at(it.x, size.width)) } }
            .pointerInput(range, rtl) {
                detectHorizontalDragGestures { event, _ -> change(at(event.position.x, size.width)) }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val part = ((value() - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0x5C787880), Capsule()))
        Box(Modifier.fillMaxWidth(part).height(6.dp).background(Accent, Capsule()))
        Box(Modifier.offset(x = (maxWidth - 20.dp) * part).width(20.dp).height(20.dp).background(Color.White, Capsule()))
    }
}
