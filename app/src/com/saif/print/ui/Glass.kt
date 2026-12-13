package com.saif.print.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.utils.InteractiveHighlight
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.shapes.Capsule
import com.saif.print.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.kyant.shapes.RoundedRectangle

val AppFont = FontFamily(
    Font(R.font.ibm_plex_thin, FontWeight.Thin),
    Font(R.font.ibm_plex_extralight, FontWeight.ExtraLight),
    Font(R.font.ibm_plex_light, FontWeight.Light),
    Font(R.font.ibm_plex_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_bold, FontWeight.Bold)
)

val White = Color.White
val Dim = Color.White.copy(alpha = 0.72f)
val Accent = Color(0xFF0091FF)

@Composable
fun Label(
    text: String,
    size: Int = 15,
    color: Color = White,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    center: Boolean = false
) {
    BasicText(
        text,
        modifier,
        style = TextStyle(
            color, size.sp, if (bold) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = AppFont,
            textAlign = if (center) TextAlign.Center else TextAlign.Start
        )
    )
}

/** A panel of options. It exports its own glass, so the toggles and sliders on it bend it. */
@Composable
fun GlassCard(
    backdrop: Backdrop,
    look: Look,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(Backdrop) -> Unit
) {
    val own = rememberLayerBackdrop()
    val liquid = LocalLiquid.current
    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .matchParentSize()
                .then(if (!liquid) Modifier.background(Solid, RoundedRectangle(look.corner.dp)) else Modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { RoundedRectangle(look.corner.dp) },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx() + look.blur.dp.toPx())
                        lens(look.height.dp.toPx(), look.amount.dp.toPx(), chromaticAberration = look.aberration)
                    },
                    highlight = { Highlight.Plain },
                    exportedBackdrop = own,
                    onDrawSurface = { drawRect(Color(0xFF121212).copy(0.46f)) }
                ))
        )
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) { content(own) }
    }
}

/** LiquidButton's glass and press, on a card-sized shape. */
@Composable
fun GlassTile(
    onClick: () -> Unit,
    backdrop: Backdrop,
    look: Look,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) { InteractiveHighlight(animationScope = animationScope) }
    val liquid = LocalLiquid.current
    Column(
        modifier
            .then(if (!liquid) Modifier
                .clip(RoundedRectangle(look.corner.dp))
                .background(if (tint != Color.Unspecified) tint else Solid)
            else Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedRectangle(look.corner.dp) },
                effects = {
                    vibrancy()
                    blur(look.blur.dp.toPx())
                    lens(look.height.dp.toPx(), look.amount.dp.toPx(), chromaticAberration = look.aberration)
                },
                highlight = {
                    val progress = interactiveHighlight.pressProgress
                    Highlight.Ambient.copy(alpha = 0.5f + 0.5f * progress)
                },
                innerShadow = {
                    InnerShadow(radius = 10f.dp * interactiveHighlight.pressProgress, alpha = interactiveHighlight.pressProgress)
                },
                layerBlock = {
                    val scale = lerp(1f, 1f + 4f.dp.toPx() / size.height, interactiveHighlight.pressProgress)
                    scaleX = scale
                    scaleY = scale
                },
                onDrawSurface = {
                    drawRect(Color.Black.copy(alpha = 0.28f))
                    if (tint != Color.Unspecified) drawRect(tint.copy(alpha = 0.55f))
                }
            ))
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .then(interactiveHighlight.modifier)
            .then(interactiveHighlight.gestureModifier)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        content = content
    )
}

@Composable
fun ToggleRow(label: String, value: Boolean, backdrop: Backdrop, onChange: (Boolean) -> Unit) {
    // The toggle keeps the first lambda it is given, so that one must read the latest value.
    val latest = rememberUpdatedState(value)
    val selected = remember { { latest.value } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(label, 15, modifier = Modifier.weight(1f).padding(end = 12.dp))
        AppToggle(selected, onChange, backdrop)
    }
}

@Composable
fun FlatButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(Capsule())
            .background(if (primary) Accent else Color.White.copy(0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Label(label, 16, center = true)
    }
}
