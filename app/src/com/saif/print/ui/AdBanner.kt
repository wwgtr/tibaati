package com.saif.print.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.key
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

private const val TAG = "AdBanner"
// Google test banner unit for development; the real unit is ca-app-pub-8840548650919051/7387118420.
private const val TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"

private object AdsRuntime {
    private var initializationStarted = false
    val initialized = mutableStateOf(false)

    fun initialize(activity: Activity) {
        if (initializationStarted) return
        initializationStarted = true
        MobileAds.initialize(activity.applicationContext) {
            initialized.value = true
        }
    }
}

@Composable
fun AdBanner() {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return
    var consentAllowsAds by remember(activity) { mutableStateOf(false) }
    val adsInitialized by AdsRuntime.initialized

    LaunchedEffect(activity) {
        val consentInformation = UserMessagingPlatform.getConsentInformation(activity)
        val requestParameters = ConsentRequestParameters.Builder().build()

        fun initializeIfAllowed() {
            if (consentInformation.canRequestAds()) {
                consentAllowsAds = true
                AdsRuntime.initialize(activity)
            }
        }

        consentInformation.requestConsentInfoUpdate(
            activity,
            requestParameters,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form failed: ${error.message}")
                    initializeIfAllowed()
                }
            },
            { error ->
                Log.w(TAG, "Consent info update failed: ${error.message}")
                initializeIfAllowed()
            }
        )
    }

    if (consentAllowsAds && adsInitialized) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth.value.toInt()
            if (width > 0) {
                val adaptiveSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, width)
                key(width) {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth(),
                        factory = { viewContext ->
                            AdView(viewContext).apply {
                                adUnitId = TEST_BANNER_UNIT_ID
                                setAdSize(adaptiveSize)
                                loadAd(AdRequest.Builder().build())
                            }
                        },
                        onRelease = { it.destroy() }
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
