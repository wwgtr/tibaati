@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.saif.print.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable2D
import androidx.compose.foundation.gestures.rememberDraggable2DState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidButton
import com.kyant.backdrop.catalog.components.LiquidSlider
import com.kyant.backdrop.catalog.utils.rememberSdfShader
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.Rectangle
import com.kyant.shapes.RoundedRectangle
import com.saif.print.R
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** One tab's page: a column that scrolls under the bars. */
@Composable
private fun Page(bottom: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottom.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
private fun Heading(title: String, subtitle: String, backdrop: Backdrop, look: Look) {
    GlassCard(backdrop, look) {
        Label(title, 28, bold = true)
        Label(subtitle, 14, Dim)
    }
}

@Composable
private fun Tile(
    model: UiModel, backdrop: Backdrop, icon: Int, label: String, detail: String,
    modifier: Modifier, onClick: () -> Unit
) {
    GlassTile(onClick, backdrop, model.look, modifier.height(132.dp)) {
        Image(painterResource(icon), null, Modifier.size(32.dp), colorFilter = ColorFilter.tint(White))
        Label(label, 16, bold = true, center = true)
        Label(detail, 12, Dim, center = true)
    }
}

@Composable
private fun Pair(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

/** The glass printer, shaped by a signed distance field as the lock screen's clock is. It can be dragged. */
@Composable
private fun Emblem(backdrop: Backdrop) {
    var offset by remember { mutableStateOf(Offset.Zero) }
    val sdfShader = rememberSdfShader(R.drawable.printer_sdf)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .graphicsLayer {
                    translationX = offset.x
                    translationY = offset.y
                }
                .draggable2D(rememberDraggable2DState { delta -> offset += delta })
                .drawPlainBackdrop(
                    backdrop = backdrop,
                    shape = { Rectangle },
                    effects = {
                        colorControls(brightness = -0.1f, contrast = 0.75f, saturation = 1.5f)
                        blur(2f.dp.toPx())
                        with(sdfShader) { apply() }
                    },
                    onDrawBackdrop = { drawBackdrop ->
                        drawBackdrop()
                        drawRect(Color.White.copy(alpha = 0.25f))
                    }
                )
                .size(140.dp)
        )
    }
}

@Composable
fun ContentScreen(model: UiModel, backdrop: Backdrop) {
    val look = model.look
    Page(130) {
        Heading("طباعتي", "اختر ما تريد طباعته", backdrop, look)
        Emblem(backdrop)
        LiquidButton({ model.tab = 2 }, backdrop, Modifier.fillMaxWidth(), surfaceColor = Color.Black.copy(0.3f)) {
            Label("🖨  " + model.printerName, 15)
        }
        Pair {
            Tile(model, backdrop, R.drawable.ic_file, "ملف", "PDF وصور وWord وExcel", Modifier.weight(1f)) { model.actions.pickFile() }
            Tile(model, backdrop, R.drawable.ic_text, "نص", "اكتب واطبع", Modifier.weight(1f)) { model.actions.writeText() }
        }
        Pair {
            Tile(model, backdrop, R.drawable.ic_web, "صفحة ويب", "من عنوانها", Modifier.weight(1f)) { model.actions.webPage() }
            Tile(model, backdrop, R.drawable.ic_receipt, "إيصال", "مواد ومجموع", Modifier.weight(1f)) { model.actions.receipt() }
        }
        Tile(model, backdrop, R.drawable.ic_code, "باركود و QR", "للملصقات والمنتجات", Modifier.fillMaxWidth()) { model.actions.barcode() }
    }
}

@Composable
fun PreviewScreen(model: UiModel, backdrop: Backdrop, content: LayerBackdrop) {
    val look = model.look
    val o = model.options
    // Recorded so that the magnifier and the page counter can bend the pages under them.
    Box(Modifier.fillMaxSize().layerBackdrop(content)) {
        Page(230) {
            Heading("المعاينة", model.status, backdrop, look)
            for (page in model.pages) {
                val image = remember(page) { page.asImageBitmap() }
                Image(
                    image, null,
                    Modifier.fillMaxWidth().aspectRatio(page.width / page.height.toFloat().coerceAtLeast(1f)),
                    contentScale = ContentScale.Fit
                )
            }
            GlassCard(backdrop, look) { card ->
                Label("عدد النسخ: " + model.copies, 16, bold = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlatButton("−", false) { model.changeCopies(model.copies - 1) }
                    val value = remember { { model.copies.toFloat() } }
                    LiquidSlider(value, { model.changeCopies(it.roundToInt()) }, 1f..99f, 0.01f, card, Modifier.weight(1f))
                    FlatButton("+", false) { model.changeCopies(model.copies + 1) }
                }
                Input("الصفحات (فارغ = الكل)، مثال: 1-3,5", model.range, KeyboardType.Text, false) { model.range = it }
                ToggleRow("أبيض وأسود (Wi-Fi)", model.gray, card) { model.gray = it; o.gray = it }
                ToggleRow("على الوجهين", model.duplex, card) { model.duplex = it; o.duplex = it }
                ToggleRow("ملء الورقة مع قص الأطراف", model.fill, card) { model.fill = it; o.fill = it }
                ToggleRow("ورق Letter بدل A4", model.letter, card) { model.letter = it; o.letter = it }
                ToggleRow("تحسين الصور (حرارية)", model.dither, card) { model.dither = it; o.dither = it }
                ToggleRow("قص الورق بعد الإيصال", model.cut, card) { model.cut = it; o.cut = it }
                ToggleRow("عدسة مكبرة", model.magnifier, card) { model.magnifier = it }
                FlatButton("تدوير 90 درجة", false, Modifier.fillMaxWidth()) { model.actions.rotate() }
                FlatButton("لوحة التحكم السريعة", false, Modifier.fillMaxWidth()) { model.controlCenter = true }
            }
        }
    }
}

@Composable
fun PrinterScreen(model: UiModel, backdrop: Backdrop) {
    val look = model.look
    Page(130) {
        Heading("الطابعة", "طريقة التوصيل ونوع الطابعة", backdrop, look)
        GlassCard(backdrop, look) {
            Label(model.printerName, 19, bold = true)
            Label(model.printerDetail, 14, Dim)
        }
        Pair {
            Tile(model, backdrop, R.drawable.ic_wifi, "Wi-Fi", "بحث تلقائي", Modifier.weight(1f)) { model.actions.searchWifi() }
            Tile(model, backdrop, R.drawable.ic_ip, "عنوان IP", "إدخال يدوي", Modifier.weight(1f)) { model.actions.addByAddress() }
        }
        Pair {
            Tile(model, backdrop, R.drawable.ic_usb, "USB", "بكابل OTG", Modifier.weight(1f)) { model.actions.chooseUsb() }
            Tile(model, backdrop, R.drawable.ic_bt, "بلوتوث", "إيصالات", Modifier.weight(1f)) { model.actions.chooseBluetooth() }
        }
        LiquidButton({ model.actions.settings() }, backdrop, Modifier.fillMaxWidth(), tint = Color(0xFFFF8D28)) {
            Label("إعدادات الطابعة ونوعها", 16)
        }
    }
}

/** The glass playground: a shape to drag, pinch and turn, and the sliders that set every glass in the app. */
@Composable
fun GlassScreen(model: UiModel, backdrop: Backdrop) {
    val look = model.look
    val animationScope = rememberCoroutineScope()
    var offset by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableStateOf(1f) }
    var rotation by remember { mutableStateOf(0f) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.setWallpaper(uri)
    }
    Page(130) {
        Heading("الزجاج", "اسحب الشكل وكبّره بإصبعين، وغيّر شكل الزجاج", backdrop, look)
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { RoundedRectangle(look.corner.dp * 2.5f) },
                        effects = {
                            vibrancy()
                            blur(look.blur.dp.toPx())
                            lens(
                                refractionHeight = look.height.dp.toPx() * 2f,
                                refractionAmount = look.amount.dp.toPx() * 2f,
                                depthEffect = true,
                                chromaticAberration = look.aberration
                            )
                        },
                        highlight = { Highlight.Plain },
                        layerBlock = {
                            translationX = offset.x
                            translationY = offset.y
                            scaleX = zoom
                            scaleY = zoom
                            rotationZ = rotation
                        }
                    )
                    .pointerInput(animationScope) {
                        fun Offset.rotateBy(angle: Float): Offset {
                            val angleInRadians = angle * (PI / 180)
                            val cos = cos(angleInRadians)
                            val sin = sin(angleInRadians)
                            return Offset((x * cos - y * sin).toFloat(), (x * sin + y * cos).toFloat())
                        }
                        detectTransformGestures { _, pan, gestureZoom, gestureRotate ->
                            val targetZoom = (zoom * gestureZoom).coerceIn(0.5f, 2f)
                            val targetRotation = rotation + gestureRotate
                            offset += pan.rotateBy(targetRotation) * targetZoom
                            zoom = targetZoom
                            rotation = targetRotation
                        }
                    }
                    .size(200.dp)
            )
        }
        GlassCard(backdrop, look) { card ->
            LookSlider("استدارة الزوايا", { look.corner }, { look.corner = it; look.save() }, 40f, card)
            LookSlider("الضبابية", { look.blur }, { look.blur = it; look.save() }, 16f, card)
            LookSlider("ارتفاع الانكسار", { look.height }, { look.height = it; look.save() }, 24f, card)
            LookSlider("قوة الانكسار", { look.amount }, { look.amount = it; look.save() }, 48f, card)
            ToggleRow("انزياح الألوان", look.aberration, card) { look.aberration = it; look.save() }
            FlatButton("إعادة الضبط", false, Modifier.fillMaxWidth()) {
                look.reset()
                offset = Offset.Zero
                zoom = 1f
                rotation = 0f
            }
        }
        GlassCard(backdrop, look) {
            Label("الخلفية", 16, bold = true)
            FlatButton("اختر صورة من المعرض", false, Modifier.fillMaxWidth()) {
                animationScope.launch {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            if (model.wallpaper != null) {
                FlatButton("رجوع للمربعات المتحركة", false, Modifier.fillMaxWidth()) { model.setWallpaper(null) }
            }
        }
    }
}

@Composable
private fun LookSlider(label: String, value: () -> Float, change: (Float) -> Unit, max: Float, backdrop: Backdrop) {
    Label(label, 14, Dim)
    val stable = remember { value }
    LiquidSlider(stable, change, 0f..max, 0.01f, backdrop)
}

@Composable
fun Input(label: String, value: String, type: KeyboardType, lines: Boolean, change: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(label, 13, Dim)
        BasicTextField(
            value,
            change,
            Modifier.fillMaxWidth(),
            singleLine = !lines,
            minLines = if (lines) 3 else 1,
            maxLines = if (lines) 8 else 1,
            keyboardOptions = KeyboardOptions(keyboardType = type),
            textStyle = TextStyle(Color.White, 16.sp),
            cursorBrush = SolidColor(Accent),
            decorationBox = { inner -> FieldBox(inner) }
        )
    }
}

@Composable
private fun FieldBox(inner: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Color.White.copy(0.12f), RoundedRectangle(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) { inner() }
}
