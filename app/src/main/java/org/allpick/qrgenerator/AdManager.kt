package org.allpick.qrgenerator

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/**
 * Manages AdMob Interstitial Ads with polite cooldown & UX safeguards:
 * - Never interrupts typing or QR customization.
 * - Shows only AFTER a PNG save completes, with a 45-second cooldown.
 */
object AdManager {
    private const val COOLDOWN_MS = 45_000L

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var isLoading = false

    @Volatile
    private var lastShownElapsedMs = 0L

    @Volatile
    private var retryCount = 0

    fun preloadInterstitial(context: Context) {
        if (BuildConfig.ADMOB_INTERSTITIAL_ID.isBlank()) return
        val appCtx = context.applicationContext
        mainHandler.post {
            if (isLoading || interstitialAd != null) return@post
            isLoading = true

            try {
                val request = AdRequest.Builder().build()
                InterstitialAd.load(
                    appCtx,
                    BuildConfig.ADMOB_INTERSTITIAL_ID,
                    request,
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            isLoading = false
                            retryCount = 0
                            interstitialAd = ad
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isLoading = false
                            interstitialAd = null
                            if (retryCount < 3) {
                                retryCount++
                                mainHandler.postDelayed({ preloadInterstitial(appCtx) }, 15_000L * retryCount)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {
                isLoading = false
                interstitialAd = null
            }
        }
    }

    fun showAfterSaveIfReady(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val now = SystemClock.elapsedRealtime()
        if (lastShownElapsedMs != 0L && (now - lastShownElapsedMs) < COOLDOWN_MS) return

        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity)
            return
        }

        interstitialAd = null
        lastShownElapsedMs = now

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                preloadInterstitial(activity.applicationContext)
            }
        }
        try {
            ad.show(activity)
        } catch (_: Throwable) {
            preloadInterstitial(activity.applicationContext)
        }
    }
}
