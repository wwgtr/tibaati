package com.saif.print.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.shapes.RoundedRectangle
import com.saif.print.R

/** Shown once, the first time the app opens. */
@Composable
fun WelcomeDialog(backdrop: Backdrop, original: Boolean, onDismiss: () -> Unit, onOpenChannel: () -> Unit) {
    val liquid = LocalLiquid.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF121212).copy(0.62f))
            .clickable(interactionSource = null, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(24.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Column(
            Modifier
                .then(if (!liquid) Modifier.background(Solid, RoundedRectangle(44f.dp)) else Modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { RoundedRectangle(44f.dp) },
                    effects = {
                        colorControls(brightness = 0f, saturation = 1.5f)
                        blur(12f.dp.toPx())
                        lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                    },
                    highlight = { Highlight.Plain },
                    onDrawSurface = { drawRect(Color(0xFF121212).copy(0.62f)) }
                ))
                .fillMaxWidth()
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Image(
                painterResource(R.drawable.ic_printer), null, Modifier.size(56.dp),
                colorFilter = ColorFilter.tint(White)
            )
            Label("أهلاً بك في طباعتي", 24, bold = true, center = true)
            Label(
                "اطبع من هاتفك عبر Wi-Fi أو USB أو بلوتوث، وامسح واسحب القطرة لأوامر سريعة.",
                15, Dim, center = true
            )
            if (!original) {
                Label("هذه نسخة مُعدَّلة من التطبيق، وليست من إصدار المطوّر الأصلي.", 12, Color(0xFFFFCC66), center = true)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FlatButton("لاحقاً", false, Modifier.weight(1f), onDismiss)
                FlatButton("ابدأ", true, Modifier.weight(1f), onDismiss)
            }
        }
    }
}
