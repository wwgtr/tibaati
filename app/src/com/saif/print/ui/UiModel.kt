package com.saif.print.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.saif.print.Job
import java.io.File

/** What the screens ask the activity to do. */
interface Actions {
    fun pickFile()
    fun writeText()
    fun webPage()
    fun receipt()
    fun barcode()
    fun searchWifi()
    fun addByAddress()
    fun chooseUsb()
    fun chooseBluetooth()
    fun settings()
    fun print(system: Boolean)
    fun rotate()
    fun refresh()
    fun savePdf()
    fun printerStatus()
    fun printerInfo()
    fun printQueue()
    fun identify()
    fun scan()
    fun findOnNetwork()
    fun savedPrinters()
    fun printerPage()
    fun testPage()
    fun paperOptions()
    fun printerOptions()
    fun savePreset()
    fun loadPreset()
    fun render(index: Int, width: Int): Bitmap?
    fun openChannel()
    fun shareApp()
    fun quick()
    fun journal()
    fun pickImages()
    fun recentFiles()
    fun printWeb(address: String)
}

class Field(val label: String, value: String, val kind: Int, val min: Int, val max: Int) {
    var text by mutableStateOf(value)

    constructor(label: String, value: String, kind: Int) : this(label, value, kind, 0, 0)

    companion object {
        const val LINE = 0
        const val LINES = 1
        const val NUMBER = 2
        const val ADDRESS = 3
        const val SLIDER = 4
    }
}

class Choice(label: String, val primary: Boolean, val keepOpen: Boolean, val onClick: Runnable) {
    var label by mutableStateOf(label)
}

/** A level out of a hundred, such as what is left of an ink; -1 where unknown. */
class Bar(val label: String, val level: Int, val color: Int)

class Sheet(
    val title: String, val fields: List<Field>, val choices: List<Choice>,
    val lines: List<String>, val bars: List<Bar>
)

/** The look of the glass, set on the fourth tab and kept. */
class Look(context: Context) {
    private val prefs = context.getSharedPreferences("look", Context.MODE_PRIVATE)
    var corner by mutableFloatStateOf(prefs.getFloat("corner", 28f))
    var blur by mutableFloatStateOf(prefs.getFloat("blur", 2f))
    var height by mutableFloatStateOf(prefs.getFloat("height", 12f))
    var amount by mutableFloatStateOf(prefs.getFloat("amount", 24f))
    var aberration by mutableStateOf(prefs.getBoolean("aberration", false))
    var liquid by mutableStateOf(prefs.getBoolean("liquid", true))

    fun save() {
        prefs.edit().putFloat("corner", corner).putFloat("blur", blur).putFloat("height", height)
            .putFloat("amount", amount).putBoolean("aberration", aberration)
            .putBoolean("liquid", liquid).apply()
    }

    fun reset() {
        corner = 28f; blur = 2f; height = 12f; amount = 24f; aberration = false
        save()
    }
}

class UiModel(private val context: Context, val options: Job.Options, val actions: Actions) {
    var tab by mutableIntStateOf(0)
    var status by mutableStateOf("لم تختر محتوى بعد")
    var printerName by mutableStateOf("")
    var printerDetail by mutableStateOf("")
    /** What the chosen printer said it can do: its print qualities (3 draft, 4 normal, 5 high). */
    var speeds by mutableStateOf<List<Int>>(emptyList())
    /** Pages a minute, black and colour; 0 where the printer does not say. */
    var ppm by mutableIntStateOf(0)
    var ppmColor by mutableIntStateOf(0)
    /** 1: it turns the paper over itself, 0: it cannot, -1: not known. */
    var autoDuplex by mutableIntStateOf(-1)
    var busy by mutableStateOf(false)
    var range by mutableStateOf("")
    val pages = mutableStateListOf<Bitmap>()
    val sheets = mutableStateListOf<Sheet>()
    var controlCenter by mutableStateOf(false)
    var magnifier by mutableStateOf(false)
    var browser by mutableStateOf(false)
    val look = Look(context)
    private val wallpaperFile = File(context.filesDir, "wallpaper")
    var wallpaper by mutableStateOf<ImageBitmap?>(load())

    fun show(title: String, fields: List<Field>, choices: List<Choice>) {
        sheets.add(Sheet(title, fields, choices, emptyList(), emptyList()))
    }

    fun show(title: String, fields: List<Field>, choices: List<Choice>, lines: List<String>, bars: List<Bar>) {
        sheets.add(Sheet(title, fields, choices, lines, bars))
    }

    private var version by mutableIntStateOf(0)
    var contentId by mutableIntStateOf(0)
        private set
    /** For each page of the content, whether it is to be printed. */
    val selected = mutableStateListOf<Boolean>()
    var viewer by mutableIntStateOf(-1)
    val original = com.saif.print.AppSignature.original(context)
    val appVersion: String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        "1.0"
    }
    private val welcomeState = mutableStateOf(
        !context.getSharedPreferences("print", android.content.Context.MODE_PRIVATE).getBoolean("welcomed", false)
    )
    var showWelcome: Boolean
        get() = welcomeState.value
        set(value) {
            welcomeState.value = value
            if (!value) context.getSharedPreferences("print", android.content.Context.MODE_PRIVATE).edit().putBoolean("welcomed", true).apply()
        }

    /** The settings, read so that the screen redraws when they change. */
    fun current(): Job.Options {
        version
        return options
    }

    fun edit(change: Job.Options.() -> Unit) {
        options.change()
        version++
        actions.refresh()
    }

    fun content(count: Int) {
        contentId++
        viewer = -1
        selected.clear()
        repeat(count) { selected.add(true) }
        range = ""
        version++
    }

    fun chosen(): List<Int> = selected.indices.filter { selected[it] }

    fun select(which: (Int) -> Boolean) {
        for (i in selected.indices) selected[i] = which(i)
        actions.refresh()
    }

    fun press(sheet: Sheet, choice: Choice) {
        if (!choice.keepOpen) sheets.remove(sheet)
        choice.onClick.run()
    }

    fun setWallpaper(uri: Uri?) {
        if (uri == null) {
            wallpaperFile.delete()
        } else {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    wallpaperFile.outputStream().use { input.copyTo(it) }
                }
            } catch (e: java.io.IOException) {
                return
            }
        }
        wallpaper = load()
    }

    private fun load(): ImageBitmap? {
        if (!wallpaperFile.exists()) return null
        return try {
            val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(wallpaperFile)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val big = maxOf(info.size.width, info.size.height)
                    if (big > 2000) decoder.setTargetSampleSize(big / 1000)
                }
            } else {
                BitmapFactory.decodeFile(wallpaperFile.path, BitmapFactory.Options().apply { inSampleSize = 2 })
            }
            bitmap?.asImageBitmap()
        } catch (e: java.io.IOException) {
            null
        }
    }
}
