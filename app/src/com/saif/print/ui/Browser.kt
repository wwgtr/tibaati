package com.saif.print.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.shapes.RoundedRectangle

/** What was typed, as an address: a site as it is, anything else searched for. */
private fun address(typed: String): String {
    val t = typed.trim()
    return when {
        t.contains("://") -> t
        t.contains('.') && !t.contains(' ') -> "https://$t"
        else -> "https://www.google.com/search?q=" + android.net.Uri.encode(t)
    }
}

/** A small browser: go to a page, sign in if needed, then print it as it is. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Browser(model: UiModel) {
    var typed by remember { mutableStateOf("") }
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    BackHandler {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else model.browser = false
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E24))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicTextField(
                typed, { typed = it },
                Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { web?.loadUrl(address(typed)) }),
                textStyle = TextStyle(Color.White, 15.sp, fontFamily = AppFont),
                cursorBrush = SolidColor(Accent),
                decorationBox = { inner ->
                    Box(
                        Modifier.fillMaxWidth().background(Color.White.copy(0.12f), RoundedRectangle(16.dp))
                            .padding(horizontal = 12.dp, vertical = 11.dp)
                    ) {
                        if (typed.isEmpty()) Label("اكتب عنواناً أو ابحث", 15, Dim)
                        inner()
                    }
                }
            )
            FlatButton("إغلاق", false) { model.browser = false }
        }
        if (progress in 1..99) {
            Box(Modifier.fillMaxWidth(progress / 100f).height(3.dp).background(Accent))
        }
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            typed = url
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    loadUrl("https://www.google.com")
                    web = this
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            onRelease = { it.destroy() }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlatButton("◀", false) { web?.goBack() }
            FlatButton("↻", false) { web?.reload() }
            FlatButton("طباعة هذه الصفحة", true, Modifier.weight(1f)) {
                val url = web?.url ?: address(typed)
                model.browser = false
                model.actions.printWeb(url)
            }
        }
    }
}
