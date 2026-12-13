@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.saif.print.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.Animatable as ColorAnimatable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.draggable2D
import androidx.compose.foundation.gestures.rememberDraggable2DState
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.text.BasicText
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import com.kyant.backdrop.catalog.components.LiquidButton
import com.kyant.backdrop.catalog.components.LiquidSlider
import com.kyant.backdrop.catalog.utils.rememberUISensor
import com.kyant.backdrop.catalog.utils.scale
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.saif.print.R
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sign

/** The Java activity's way into Compose. */
fun showApp(activity: ComponentActivity, host: androidx.compose.ui.platform.ComposeView, model: UiModel) {
    host.setContent {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { App(model) }
    }
}

@Composable
private fun App(model: UiModel) {
    val wall = rememberLayerBackdrop()
    val screens = rememberLayerBackdrop()
    val pages = rememberLayerBackdrop()
    // What the floating glass bends: the wallpaper with the screen on it.
    val all = rememberCombinedBackdrop(wall, screens)

    BackHandler(model.sheets.isNotEmpty() || model.viewer >= 0 || model.controlCenter || model.tab != 0) {
        when {
            model.sheets.isNotEmpty() -> model.sheets.removeAt(model.sheets.lastIndex)
            model.viewer >= 0 -> model.viewer = -1
            model.controlCenter -> model.controlCenter = false
            else -> model.tab = 0
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0E24))) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (model.controlCenter) renderEffect = BlurEffect(4.dp.toPx(), 4.dp.toPx())
                }
        ) {
            Box(Modifier.fillMaxSize().layerBackdrop(wall)) {
                val picture = model.wallpaper
                if (picture == null) Squares(Modifier.fillMaxSize())
                else Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Box(Modifier.fillMaxSize().layerBackdrop(screens)) {
                when (model.tab) {
                    0 -> ContentScreen(model, wall)
                    1 -> PreviewScreen(model, wall, pages)
                    2 -> PrinterScreen(model, wall)
                    3 -> GlassScreen(model, wall)
                    else -> AboutScreen(model, wall)
                }
            }
        }

        ProgressiveBlur(all)

        if (model.tab == 1) {
            val overPages = rememberCombinedBackdrop(wall, pages)
            if (model.pages.isNotEmpty()) PageBadge(model, overPages)
            if (model.magnifier) Magnifier(wall, pages)
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (model.tab == 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiquidButton(
                        { if (!model.busy) model.actions.print(false) }, all,
                        Modifier.weight(1f).graphicsLayer { alpha = if (model.busy) 0.5f else 1f },
                        tint = Accent
                    ) { Label(if (model.busy) "جارٍ الإرسال…" else "طباعة", 18, bold = true) }
                    LiquidButton(
                        { if (!model.busy) model.actions.print(true) }, all,
                        surfaceColor = Color.Black.copy(0.3f)
                    ) { Label("أندرويد", 15) }
                }
            }
            Tabs(model, all)
        }

        if (model.controlCenter) ControlCenter(model, all)
        if (model.viewer >= 0 && model.selected.isNotEmpty()) Viewer(model)
        if (model.showWelcome) WelcomeDialog(all, model.original, { model.showWelcome = false }, {})
        model.sheets.lastOrNull()?.let { SheetDialog(model, it, all) }
    }
}

@Composable
private fun Tabs(model: UiModel, backdrop: Backdrop) {
    val selected = remember(model) { { model.tab } }
    LiquidBottomTabs(
        selectedTabIndex = selected,
        onTabSelected = { model.tab = it },
        backdrop = backdrop,
        tabsCount = 5,
        modifier = Modifier.fillMaxWidth()
    ) {
        val names = listOf("المحتوى", "المعاينة", "الطابعة", "الزجاج", "عن التطبيق")
        val icons = listOf(R.drawable.ic_file, R.drawable.ic_eye, R.drawable.ic_printer, R.drawable.ic_text, R.drawable.ic_about)
        repeat(5) { index ->
            LiquidBottomTab({ model.tab = index }) {
                Image(painterResource(icons[index]), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(White))
                Label(names[index], 12)
            }
        }
    }
}

/** The page fades into blur behind the status bar. */
@Composable
private fun ProgressiveBlur(backdrop: Backdrop) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val tintColor = Color(0xFF0B0E24)
    Box(
        Modifier
            .drawPlainBackdrop(
                backdrop = backdrop,
                shape = { androidx.compose.ui.graphics.RectangleShape },
                effects = {
                    blur(4f.dp.toPx())
                    runtimeShaderEffect(
                        "AlphaMask",
                        """
uniform shader content;

uniform float2 size;
layout(color) uniform half4 tint;
uniform float tintIntensity;

half4 main(float2 coord) {
    float blurAlpha = smoothstep(size.y, size.y * 0.5, coord.y);
    float tintAlpha = smoothstep(size.y, size.y * 0.5, coord.y);
    return mix(content.eval(coord) * blurAlpha, tint * tintAlpha, tintIntensity);
}""",
                        "content"
                    ) {
                        setFloatUniform("size", size.width, size.height)
                        setColorUniform("tint", tintColor)
                        setFloatUniform("tintIntensity", 0.8f)
                    }
                }
            )
            .fillMaxWidth()
            .height(top + 16.dp)
    )
}

/** The page count, on glass that reads the light behind it; it can be moved, pinched and turned. */
@Composable
private fun PageBadge(model: UiModel, backdrop: Backdrop) {
    val layer = rememberGraphicsLayer()
    val luminanceAnimation = remember { Animatable(0f) }
    val contentColorAnimation = remember { ColorAnimatable(Color.White) }
    LaunchedEffect(layer) {
        val buffer = IntArray(25)
        while (isActive) {
            val imageBitmap = layer.toImageBitmap()
            val thumbnail = imageBitmap.scale(5, 5)
            thumbnail.readPixels(buffer)
            val averageLuminance =
                buffer.sumOf { argb ->
                    val r = (argb shr 16 and 0xFF) / 255f
                    val g = (argb shr 8 and 0xFF) / 255f
                    val b = (argb and 0xFF) / 255f
                    0.2126 * r + 0.7152 * g + 0.0722 * b
                } / buffer.size
            launch {
                contentColorAnimation.animateTo(if (averageLuminance > 0.5f) Color.Black else Color.White, tween(1000))
            }
            luminanceAnimation.animateTo(averageLuminance.toFloat(), tween(1000))
        }
    }

    var offset by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableStateOf(1f) }
    var rotation by remember { mutableStateOf(0f) }

    Box(Modifier.statusBarsPadding().padding(20.dp).fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
        Box(
            Modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RoundedRectangle(24f.dp) },
                    effects = {
                        val l = (luminanceAnimation.value * 2f - 1f).let { sign(it) * it * it }
                        colorControls(
                            brightness = if (l > 0f) lerp(0.1f, 0.5f, l) else lerp(0.1f, -0.2f, -l),
                            contrast = if (l > 0f) lerp(1f, 0f, l) else 1f,
                            saturation = 1.5f
                        )
                        blur(if (l > 0f) lerp(8f.dp.toPx(), 16f.dp.toPx(), l) else lerp(8f.dp.toPx(), 2f.dp.toPx(), -l))
                        lens(24f.dp.toPx(), size.minDimension / 2f, depthEffect = true)
                    },
                    highlight = { Highlight.Plain },
                    layerBlock = {
                        translationX = offset.x
                        translationY = offset.y
                        scaleX = zoom
                        scaleY = zoom
                        rotationZ = rotation
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    },
                    onDrawBackdrop = { drawBackdrop ->
                        drawBackdrop()
                        layer.record { drawBackdrop() }
                    }
                )
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, gestureZoom, gestureRotate ->
                        offset += pan * zoom
                        zoom = (zoom * gestureZoom).coerceIn(0.6f, 2.5f)
                        rotation += gestureRotate
                    }
                }
                .size(76.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                "${model.pages.size}\nصفحة",
                style = TextStyle(Color.Unspecified, 15.sp, fontFamily = AppFont, textAlign = TextAlign.Center),
                color = { contentColorAnimation.value }
            )
        }
    }
}

@Composable
private fun Magnifier(wall: Backdrop, content: LayerBackdrop) {
    val cursorBackdrop = rememberLayerBackdrop()
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .graphicsLayer {
                    translationX = offset.x
                    translationY = offset.y
                }
                .draggable2D(rememberDraggable2DState { delta -> offset += delta })
                .layerBackdrop(cursorBackdrop)
                .background(Accent, Capsule())
                .size(8f.dp, 28f.dp)
        )
        Box(
            Modifier
                .graphicsLayer {
                    translationX = offset.x
                    translationY = offset.y - 80f.dp.toPx()
                }
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(wall, content, cursorBackdrop),
                    shape = { Capsule() },
                    effects = {
                        lens(8f.dp.toPx(), 24f.dp.toPx(), depthEffect = true, chromaticAberration = true)
                    },
                    innerShadow = { InnerShadow(radius = 16f.dp) },
                    onDrawBackdrop = { drawBackdrop ->
                        withTransform(
                            {
                                scale(1.5f, 1.5f)
                                translate(top = with(this@drawBackdrop) { -80f.dp.toPx() })
                            },
                            drawBackdrop
                        )
                    }
                )
                .size(160f.dp, 110f.dp)
        )
    }
}

/** Round switches that spring in, lit from the side the phone is tilted to. */
@Composable
private fun ControlCenter(model: UiModel, backdrop: Backdrop) {
    val animationScope = rememberCoroutineScope()
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(0.5f, 300f, 0.001f)) }

    val uiSensor = rememberUISensor()
    val o = model.current()
    val items: List<Triple<String, Boolean, () -> Unit>> = listOf(
        Triple("رمادي", o.color == 1, { model.edit { color = if (color == 1) 0 else 1 } }),
        Triple("وجهين", o.duplex, { model.edit { duplex = !duplex } }),
        Triple("ملء", o.fill, { model.edit { fill = !fill } }),
        Triple("2 بورقة", o.perSheet == 2, { model.edit { perSheet = if (perSheet == 2) 1 else 2 } }),
        Triple("ترقيم", o.numbers, { model.edit { numbers = !numbers } }),
        Triple("قص", o.cut, { model.edit { cut = !cut } }),
        Triple("تدوير", false, { model.actions.rotate() }),
        Triple("Wi-Fi", false, { model.controlCenter = false; model.actions.searchWifi() }),
        Triple("العدسة", model.magnifier, { model.magnifier = !model.magnifier })
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(0.4f))
            .clickable(interactionSource = null, indication = null) { model.controlCenter = false }
            .draggable(
                rememberDraggableState { delta ->
                    animationScope.launch { enter.snapTo((enter.value + delta / 1000f).fastCoerceIn(0f, 1.2f)) }
                },
                Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (velocity < 0f) model.controlCenter = false
                    else enter.animateTo(1f, spring(0.5f, 300f, 0.001f))
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (row in items.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    for ((name, on, press) in row) {
                        Box(
                            Modifier
                                .drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { RoundedRectangle(42.dp) },
                                    effects = {
                                        val progress = enter.value.fastCoerceIn(0f, 1f)
                                        vibrancy()
                                        lens(24f.dp.toPx() * progress, 48f.dp.toPx() * progress, depthEffect = true)
                                    },
                                    highlight = {
                                        Highlight(style = HighlightStyle.Default(angle = uiSensor.gravityAngle, falloff = 2f))
                                    },
                                    shadow = null,
                                    layerBlock = {
                                        val progress = enter.value
                                        translationY = -48f.dp.toPx() * (1f - progress)
                                        alpha = EaseIn.transform(progress.fastCoerceIn(0f, 1f))
                                    },
                                    onDrawSurface = { drawRect(if (on) Accent else Color.White.copy(0.2f)) }
                                )
                                .clickable(interactionSource = null, indication = null, onClick = press)
                                .size(84.dp),
                            contentAlignment = Alignment.Center
                        ) { Label(name, 14, bold = true, center = true) }
                    }
                }
            }
        }
    }
}

/** One page large: swipe between pages, pinch to look closer, and tick it for printing. */
@Composable
private fun Viewer(model: UiModel) {
    val count = model.selected.size
    val pager = rememberPagerState(initialPage = model.viewer.coerceIn(0, count - 1)) { model.selected.size }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF20B0E24))
            .clickable(interactionSource = null, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("صفحة ${pager.currentPage + 1} من $count", 18, bold = true, modifier = Modifier.weight(1f))
            FlatButton("إغلاق", false) { model.viewer = -1 }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 12.dp) { index ->
            val picture = rememberPage(model, index, 1400)
            var zoom by remember { mutableStateOf(1f) }
            var moved by remember { mutableStateOf(Offset.Zero) }
            val gesture = rememberTransformableState { change, pan, _ ->
                zoom = (zoom * change).coerceIn(1f, 6f)
                moved = if (zoom == 1f) Offset.Zero else moved + pan * zoom
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .transformable(gesture, canPan = { zoom > 1f }),
                contentAlignment = Alignment.Center
            ) {
                if (picture != null) {
                    Image(
                        picture, null,
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = moved.x
                            translationY = moved.y
                        },
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Label("جارٍ التحميل…", 15, Dim)
                }
            }
        }
        val current = pager.currentPage
        val on = model.selected.getOrElse(current) { false }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlatButton(if (on) "✓ محددة للطباعة" else "غير محددة", on, Modifier.weight(1f)) {
                if (current < count) {
                    model.selected[current] = !on
                    model.actions.refresh()
                }
            }
            FlatButton("هذه الصفحة فقط", false, Modifier.weight(1f)) {
                model.select { it == current }
                model.viewer = -1
            }
        }
    }
}

@Composable
private fun SheetDialog(model: UiModel, sheet: Sheet, backdrop: Backdrop) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF121212).copy(0.56f))
            .clickable(interactionSource = null, indication = null) { model.sheets.remove(sheet) }
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RoundedRectangle(44f.dp) },
                    effects = {
                        colorControls(brightness = 0f, saturation = 1.5f)
                        blur(12f.dp.toPx())
                        lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                    },
                    highlight = { Highlight.Plain },
                    onDrawSurface = { drawRect(Color(0xFF121212).copy(0.62f)) }
                )
                // Taps inside the panel stay inside it.
                .clickable(interactionSource = null, indication = null) {}
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Label(sheet.title, 22, bold = true)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (line in sheet.lines) Label(line, 14, Dim)
                for (bar in sheet.bars) SupplyBar(bar)
                for (field in sheet.fields) SheetField(field, backdrop)
                for (choice in sheet.choices) {
                    FlatButton(choice.label, choice.primary, Modifier.fillMaxWidth()) { model.press(sheet, choice) }
                }
            }
        }
    }
}

@Composable
private fun SupplyBar(bar: Bar) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(bar.label + " · " + if (bar.level < 0) "غير معروف" else "${bar.level}%", 13)
        Box(Modifier.fillMaxWidth().height(10.dp).background(Color.White.copy(0.18f), Capsule())) {
            if (bar.level > 0) {
                // A black ink would not show on the dark panel: it is drawn grey.
                val color = if (bar.color == 0xFF000000.toInt()) Color(0xFF9E9E9E) else Color(bar.color)
                Box(Modifier.fillMaxWidth(bar.level / 100f).height(10.dp).background(color, Capsule()))
            }
        }
    }
}

@Composable
private fun SheetField(field: Field, backdrop: Backdrop) {
    if (field.kind == Field.SLIDER) {
        Label(field.label + ": " + field.text, 14, Dim)
        val value = remember(field) { { field.text.toFloatOrNull() ?: field.min.toFloat() } }
        LiquidSlider(
            value, { field.text = it.roundToInt().toString() },
            field.min.toFloat()..field.max.toFloat(), 0.01f, backdrop
        )
        return
    }
    val type = when (field.kind) {
        Field.NUMBER -> KeyboardType.Decimal
        Field.ADDRESS -> KeyboardType.Uri
        else -> KeyboardType.Text
    }
    Input(field.label, field.text, type, field.kind == Field.LINES) { field.text = it }
}
