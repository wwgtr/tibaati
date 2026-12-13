package com.saif.print.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import com.saif.print.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A source page drawn away from the screen's thread. */
@Composable
fun rememberPage(model: UiModel, index: Int, width: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, model.contentId, index, width) {
        value = withContext(Dispatchers.IO) { model.actions.render(index, width)?.asImageBitmap() }
    }
    return picture
}

/** Every page of the content, to be ticked for printing or opened large. */
@Composable
fun PageStrip(model: UiModel, backdrop: Backdrop) {
    if (model.selected.isEmpty()) return
    GlassCard(backdrop, model.look) {
        Label("اختر الصفحات: " + model.chosen().size + " من " + model.selected.size, 17, bold = true)
        Label("اضغط الصفحة لتحديدها، و«تكبير» لعرضها", 12, Dim)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(model.selected.size) { index -> Thumbnail(model, index) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlatButton("الكل", false, Modifier.weight(1f)) { model.select { true } }
            FlatButton("لا شيء", false, Modifier.weight(1f)) { model.select { false } }
            FlatButton("عكس", false, Modifier.weight(1f)) { model.select { !model.selected[it] } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlatButton("الفردية", false, Modifier.weight(1f)) { model.select { it % 2 == 0 } }
            FlatButton("الزوجية", false, Modifier.weight(1f)) { model.select { it % 2 == 1 } }
        }
        Input("أو اكتب النطاق، مثال: 1-3,5", model.range, KeyboardType.Text, false) { text ->
            model.range = text
            val pages = com.saif.print.core.Select.pages(text, model.selected.size, 0, false).toHashSet()
            // A half-typed range leaves the ticks as they were.
            if (pages.isNotEmpty()) model.select { it in pages }
        }
    }
}

@Composable
private fun Thumbnail(model: UiModel, index: Int) {
    val picture = rememberPage(model, index, 220)
    val on = model.selected.getOrElse(index) { false }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(100.dp, 140.dp)
                .background(Color.White, RoundedRectangle(10.dp))
                .border(if (on) 4.dp else 1.dp, if (on) Accent else Color.Gray, RoundedRectangle(10.dp))
                .clickable {
                    if (index < model.selected.size) {
                        model.selected[index] = !on
                        model.actions.refresh()
                    }
                }
                .padding(5.dp),
            contentAlignment = Alignment.Center
        ) {
            if (picture != null) Image(picture, "صفحة ${index + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            if (on) {
                Box(Modifier.align(Alignment.TopStart).background(Accent, RoundedRectangle(8.dp)).padding(horizontal = 6.dp)) {
                    Label("✓", 14, bold = true)
                }
            }
        }
        Label("${index + 1}", 13)
        FlatButton("تكبير", false, Modifier.width(100.dp)) { model.viewer = index }
    }
}

/** A card that opens and closes, so that the many settings stay in order. */
@Composable
private fun Section(model: UiModel, backdrop: Backdrop, title: String, content: @Composable (Backdrop) -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    GlassCard(backdrop, model.look) { card ->
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Label(title, 17, bold = true, modifier = Modifier.weight(1f))
            Label(if (open) "▲" else "▼", 13, Dim)
        }
        if (open) content(card)
    }
}

@Composable
private fun Pick(label: String, names: List<String>, at: Int, change: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(label, 13, Dim)
        for (row in names.indices.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in row) FlatButton(names[i], i == at, Modifier.weight(1f)) { change(i) }
            }
        }
    }
}

@Composable
private fun Amount(label: String, value: Int, range: IntRange, backdrop: Backdrop, change: (Int) -> Unit) {
    Label("$label: $value", 14, Dim)
    // The slider keeps the first lambdas it is given, so they read the latest value.
    val latest = androidx.compose.runtime.rememberUpdatedState(value)
    val latestChange = androidx.compose.runtime.rememberUpdatedState(change)
    val read = remember { { latest.value.toFloat() } }
    AppSlider(
        read,
        { if (it.roundToInt() != latest.value) latestChange.value(it.roundToInt()) },
        range.first.toFloat()..range.last.toFloat(), backdrop
    )
}

@Composable
private fun Flag(model: UiModel, label: String, backdrop: Backdrop, read: (Job.Options) -> Boolean, set: Job.Options.(Boolean) -> Unit) {
    ToggleRow(label, read(model.current()), backdrop) { value -> model.edit { set(value) } }
}

@Composable
private fun Text(model: UiModel, label: String, read: (Job.Options) -> String, set: Job.Options.(String) -> Unit) {
    var typed by remember(read(model.current()).isEmpty()) { mutableStateOf(read(model.options)) }
    Input(label, typed, KeyboardType.Text, false) {
        typed = it.take(60)
        model.edit { set(typed.trim()) }
    }
}

/** Speed against quality, from what the printer itself offers, with how long the job should take. */
@Composable
private fun Speed(model: UiModel, o: Job.Options) {
    val names = mapOf(3 to "سريعة", 4 to "عادية", 5 to "بطيئة · أجود")
    // A printer that has not said offers the three.
    val offered = model.speeds.filter { it in names }.ifEmpty { listOf(3, 4, 5) }
    val values = listOf(0) + offered
    Pick("سرعة الطباعة", listOf("تلقائية") + offered.map { names.getValue(it) }, values.indexOf(o.quality).coerceAtLeast(0)) {
        model.edit { quality = values[it] }
    }
    val sheets = run {
        var faces = model.chosen().size * o.copies
        if (o.perSheet > 1) faces = (faces + o.perSheet - 1) / o.perSheet
        faces
    }
    val rate = if (o.color == 0 && model.ppmColor > 0) model.ppmColor else model.ppm
    val text = buildString {
        if (model.ppm > 0) {
            append("طابعتك: ${model.ppm} صفحة بالدقيقة")
            if (model.ppmColor > 0) append("، ${model.ppmColor} ملونة")
            append(".")
        } else {
            append("الطابعة لم تعلن سرعتها.")
        }
        if (rate > 0 && sheets > 0) {
            val factor = when (o.quality) { 3 -> 0.8; 5 -> 1.8; else -> 1.0 } * if (o.duplex) 1.6 else 1.0
            val seconds = (sheets * 60.0 / rate * factor).toInt().coerceAtLeast(5)
            append(" هذه المهمة ≈ ")
            append(if (seconds < 60) "$seconds ثانية" else "${(seconds + 30) / 60} دقيقة")
            append(" بعد بدء الطباعة.")
        }
        when (o.quality) {
            3 -> append(" السريعة توفر الحبر وتخفف الدقة.")
            5 -> append(" البطيئة أدق للصور والخطوط الصغيرة.")
        }
    }
    Label(text, 12, Dim)
}

@Composable
fun PrintSettings(model: UiModel, backdrop: Backdrop) {
    // What is changed most, always in sight.
    GlassCard(backdrop, model.look) {
        val o = model.current()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlatButton("−", false) { model.edit { copies = (copies - 1).coerceAtLeast(1) } }
            Label("النسخ: ${o.copies}", 16, bold = true, modifier = Modifier.weight(1f), center = true)
            FlatButton("+", false) { model.edit { copies = (copies + 1).coerceAtMost(99) } }
        }
        val side = when {
            o.manualDuplex -> 3
            !o.duplex -> 0
            o.shortEdge -> 2
            else -> 1
        }
        Pick("الطباعة على الوجهين", listOf("وجه واحد", "وجهين: كتاب", "وجهين: تقويم", "وجهين يدوياً"), side) {
            model.edit { duplex = it == 1 || it == 2; shortEdge = it == 2; manualDuplex = it == 3 }
        }
        Label(
            when (side) {
                1, 2 -> when (model.autoDuplex) {
                    1 -> "✓ طابعتك تقلب الورقة وحدها: صفحة 1 على الوجه وصفحة 2 على الظهر، وهكذا. " +
                        (if (side == 1) "القلب من الحافة الطويلة، مثل الكتاب." else "القلب من الحافة القصيرة، للأوراق العرضية.") +
                        " ضع ورقاً عادياً A4 أو A5 أو Letter."
                    0 -> "طابعتك لا تقلب الورقة وحدها: سيطبع التطبيق الوجه الأول، ثم يطلب منك قلب الورق لطباعة الظهر."
                    else -> "الطابعة تقلب الورقة وتطبع على ظهرها. إن لم تدعم ذلك يكمل التطبيق يدوياً."
                }
                3 -> "تُطبع الأمامية، ثم تقلب الورق وتعيده، فتُطبع الخلفية"
                else -> "على وجه واحد من الورقة"
            }, 12, Dim
        )
        Speed(model, o)
        Pick("اللون", listOf("ملون", "رمادي", "أبيض وأسود"), o.color) { model.edit { color = it } }
    }
    Section(model, backdrop, "النسخ والترتيب") { card ->
        val o = model.current()
        Flag(model, "ترتيب النسخ كمجموعات كاملة", card, { it.collate }) { collate = it }
        Flag(model, "طباعة من الصفحة الأخيرة", card, { it.reverse }) { reverse = it }
        Pick("أوجه محددة فقط", listOf("الكل", "الأمامية فقط", "الخلفية فقط"), o.faces) {
            model.edit { faces = it }
        }
    }
    Section(model, backdrop, "اللون والصورة") { card ->
        val o = model.current()
        Amount("السطوع", o.brightness, -100..100, card) { model.edit { brightness = it } }
        Amount("التباين", o.contrast, -100..100, card) { model.edit { contrast = it } }
        Amount("تشبع الألوان", o.saturation, -100..100, card) { model.edit { saturation = it } }
        Flag(model, "صورة سالبة", card, { it.negative }) { negative = it }
        Flag(model, "انعكاس مرآة (للطبع الحراري على القماش)", card, { it.mirror }) { mirror = it }
        Flag(model, "تنقيط الصور (طابعات حرارية)", card, { it.dither }) { dither = it }
    }
    Section(model, backdrop, "الورق والحجم") { card ->
        val o = model.current()
        FlatButton("مقاس الورق: " + (o.media.split("_").getOrNull(1)?.uppercase() ?: if (o.letter) "LETTER" else "A4"),
            false, Modifier.fillMaxWidth()) { model.actions.paperOptions() }
        Pick("الاتجاه", listOf("تلقائي", "طولي", "عرضي"), o.orientation) { model.edit { orientation = it } }
        Pick("الملاءمة", listOf("كامل الصفحة", "ملء الورقة"), if (o.fill) 1 else 0) { model.edit { fill = it == 1 } }
        Amount("تكبير / تصغير %", o.scale, 25..200, card) { model.edit { scale = it } }
        Pick("الهوامش", listOf("بدون", "ضيقة", "عادية", "واسعة"), listOf(0, 4, 10, 20).indexOf(o.margin).coerceAtLeast(0)) {
            model.edit { margin = listOf(0, 4, 10, 20)[it] }
        }
        val dpis = listOf("", "300x300", "600x600", "1200x1200")
        Pick("الدقة (dpi)", listOf("تلقائية", "300", "600", "1200"), dpis.indexOf(o.resolution).coerceAtLeast(0)) {
            model.edit { resolution = dpis[it] }
        }
        val kinds = listOf("", "stationery", "photographic-glossy", "photographic-matte", "labels", "envelope")
        Pick("نوع الورق", listOf("تلقائي", "عادي", "صور لامع", "صور مطفي", "ملصقات", "ظرف"),
            kinds.indexOf(o.mediaType).coerceAtLeast(0)) { model.edit { mediaType = kinds[it] } }
        val aims = listOf("", "text", "photo", "graphic", "text-and-graphic")
        Pick("تحسين المحتوى", listOf("تلقائي", "نصوص", "صور", "رسوم", "نص ورسوم"), aims.indexOf(o.optimize).coerceAtLeast(0)) {
            model.edit { optimize = aims[it] }
        }
        Flag(model, "صورة بلا حواف (حتى طرف الورقة)", card, { it.borderless }) {
            borderless = it
            if (it) fill = true
        }
        Flag(model, "قص الورق بعد الإيصال", card, { it.cut }) { cut = it }
    }
    Section(model, backdrop, "تخطيط الصفحات") { card ->
        val o = model.current()
        val counts = listOf(1, 2, 4, 6, 9, 16)
        Pick("صفحات في كل ورقة", counts.map { it.toString() }, counts.indexOf(o.perSheet).coerceAtLeast(0)) {
            model.edit { perSheet = counts[it]; booklet = false; poster = 1 }
        }
        Flag(model, "إطار حول كل صفحة", card, { it.border }) { border = it }
        Flag(model, "ترتيب من اليمين لليسار", card, { it.rtl }) { rtl = it }
        Flag(model, "كتيب مطوي", card, { it.booklet }) { booklet = it; if (it) { perSheet = 1; poster = 1 } }
        Pick("ملصق جداري (صفحة على عدة أوراق)", listOf("لا", "4 أوراق", "9 أوراق"), o.poster - 1) {
            model.edit { poster = it + 1; if (it > 0) { perSheet = 1; booklet = false } }
        }
        FlatButton("تدوير 90 درجة", false, Modifier.fillMaxWidth()) { model.actions.rotate() }
    }
    Section(model, backdrop, "إضافات على الورقة") { card ->
        Text(model, "علامة مائية", { it.watermark }) { watermark = it }
        Text(model, "عنوان أعلى الصفحة", { it.header }) { header = it }
        Flag(model, "ترقيم الأوراق", card, { it.numbers }) { numbers = it }
        Flag(model, "التاريخ والوقت أسفل الصفحة", card, { it.stamp }) { stamp = it }
        if (LocalLiquid.current) ToggleRow("عدسة مكبرة على المعاينة", model.magnifier, card) { model.magnifier = it }
    }
    Section(model, backdrop, "الطابعة والإعدادات المحفوظة") {
        FlatButton("الأدراج والتدبيس وكل ما تعلنه الطابعة", false, Modifier.fillMaxWidth()) { model.actions.printerOptions() }
        FlatButton("حفظ هذه الإعدادات", false, Modifier.fillMaxWidth()) { model.actions.savePreset() }
        FlatButton("إعداداتي المحفوظة", false, Modifier.fillMaxWidth()) { model.actions.loadPreset() }
        FlatButton("إرجاع الإعدادات الافتراضية", false, Modifier.fillMaxWidth()) {
            model.edit { load(Job.Options().save()) }
        }
        FlatButton("حفظ PDF", false, Modifier.fillMaxWidth()) { model.actions.savePdf() }
    }
}
