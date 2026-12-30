package org.allpick.qrgenerator

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages AdMob Interstitial Ads with unified pre-use + post-use flow and ad-free bypass:
 * - Skips all ads immediately when AdFreeBillingManager.isAdFree(context) is true.
 * - Pre-use interstitial shows on first use with 0 cooldown, then respects a 75s cooldown,
 *   waiting up to 2200ms if an ad is still loading so actions never hang.
 * - Post-use interstitial shows after save/scan completion with a 90s cooldown.
 */
object AdManager {
    private const val PRE_USE_COOLDOWN_MS = 75_000L
    private const val COOLDOWN_MS = 90_000L
    private const val PRE_USE_WAIT_TIMEOUT_MS = 2_200L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingLoadWaiters = CopyOnWriteArrayList<(InterstitialAd?) -> Unit>()

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var isLoading = false

    @Volatile
    private var lastShownElapsedMs = 0L

    @Volatile
    private var retryCount = 0

    private fun isRobolectric(): Boolean {
        return (Build.FINGERPRINT ?: "").contains("robolectric", ignoreCase = true)
    }

    fun clearCachedAd() {
        interstitialAd = null
        isLoading = false
        notifyWaiters(null)
    }

    fun preloadInterstitial(context: Context) {
        if (isRobolectric()) return
        if (BuildConfig.ADMOB_INTERSTITIAL_ID.isBlank()) return
        val appCtx = context.applicationContext
        if (AdFreeBillingManager.isAdFree(appCtx)) {
            interstitialAd = null
            notifyWaiters(null)
            return
        }

        mainHandler.post {
            if (AdFreeBillingManager.isAdFree(appCtx)) {
                interstitialAd = null
                notifyWaiters(null)
                return@post
            }
            val loaded = interstitialAd
            if (loaded != null) {
                notifyWaiters(loaded)
                return@post
            }
            if (isLoading) return@post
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
                            if (AdFreeBillingManager.isAdFree(appCtx)) {
                                interstitialAd = null
                                notifyWaiters(null)
                            } else {
                                interstitialAd = ad
                                notifyWaiters(ad)
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isLoading = false
                            interstitialAd = null
                            notifyWaiters(null)
                            if (retryCount < 3 && !AdFreeBillingManager.isAdFree(appCtx)) {
                                retryCount++
                                mainHandler.postDelayed(
                                    { preloadInterstitial(appCtx) },
                                    15_000L * retryCount
                                )
                            }
                        }
                    }
                )
            } catch (_: Throwable) {
                isLoading = false
                interstitialAd = null
                notifyWaiters(null)
            }
        }
    }

    fun showBeforeAction(activity: Activity, onProceed: () -> Unit) {
        val proceeded = AtomicBoolean(false)
        fun proceedOnce() {
            if (proceeded.compareAndSet(false, true)) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    onProceed()
                } else {
                    mainHandler.post { onProceed() }
                }
            }
        }

        if (isRobolectric() ||
            activity.isFinishing ||
            activity.isDestroyed ||
            AdFreeBillingManager.isAdFree(activity) ||
            BuildConfig.ADMOB_INTERSTITIAL_ID.isBlank()
        ) {
            proceedOnce()
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (lastShownElapsedMs != 0L && (now - lastShownElapsedMs) < PRE_USE_COOLDOWN_MS) {
            preloadInterstitial(activity)
            proceedOnce()
            return
        }

        val readyAd = interstitialAd
        if (readyAd != null) {
            interstitialAd = null
            showInterstitialWithCallback(activity, readyAd, ::proceedOnce)
            return
        }

        val handled = AtomicBoolean(false)
        lateinit var waiter: (InterstitialAd?) -> Unit
        val timeoutRunnable = Runnable {
            pendingLoadWaiters.remove(waiter)
            if (handled.compareAndSet(false, true)) {
                proceedOnce()
            }
        }
        waiter = { _ ->
            pendingLoadWaiters.remove(waiter)
            mainHandler.removeCallbacks(timeoutRunnable)
            if (handled.compareAndSet(false, true)) {
                val adToShow = interstitialAd
                if (adToShow != null &&
                    !activity.isFinishing &&
                    !activity.isDestroyed &&
                    !AdFreeBillingManager.isAdFree(activity)
                ) {
                    interstitialAd = null
                    showInterstitialWithCallback(activity, adToShow, ::proceedOnce)
                } else {
                    proceedOnce()
                }
            }
        }

        pendingLoadWaiters.add(waiter)
        mainHandler.postDelayed(timeoutRunnable, PRE_USE_WAIT_TIMEOUT_MS)
        preloadInterstitial(activity)
    }

    fun showAfterSaveIfReady(activity: Activity) {
        if (isRobolectric() ||
            activity.isFinishing ||
            activity.isDestroyed ||
            AdFreeBillingManager.isAdFree(activity)
        ) {
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (lastShownElapsedMs != 0L && (now - lastShownElapsedMs) < COOLDOWN_MS) return

        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity)
            return
        }

        interstitialAd = null
        lastShownElapsedMs = now

        val appCtx = activity.applicationContext
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(appCtx)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                preloadInterstitial(appCtx)
            }
        }
        try {
            ad.show(activity)
        } catch (_: Throwable) {
            preloadInterstitial(appCtx)
        }
    }

    private fun showInterstitialWithCallback(
        activity: Activity,
        ad: InterstitialAd,
        proceedOnce: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed || AdFreeBillingManager.isAdFree(activity)) {
            proceedOnce()
            return
        }
        val appCtx = activity.applicationContext
        lastShownElapsedMs = SystemClock.elapsedRealtime()
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(appCtx)
                proceedOnce()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                preloadInterstitial(appCtx)
                proceedOnce()
            }
        }
        try {
            ad.show(activity)
        } catch (_: Throwable) {
            preloadInterstitial(appCtx)
            proceedOnce()
        }
    }

    private fun notifyWaiters(ad: InterstitialAd?) {
        if (pendingLoadWaiters.isEmpty()) return
        val snapshot = pendingLoadWaiters.toList()
        pendingLoadWaiters.clear()
        for (waiter in snapshot) {
            try {
                waiter(ad)
            } catch (_: Throwable) {
                // Keep waiter dispatch resilient
            }
        }
    }
}
