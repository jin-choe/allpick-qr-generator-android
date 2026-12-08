package org.allpick.qrgenerator

import android.app.Application
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AllpickQrApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        try {
            AdFreeBillingManager.initialize(this)
        } catch (_: Throwable) {
            // Never crash app startup if BillingClient is unavailable
        }
        appScope.launch {
            try {
                MobileAds.initialize(this@AllpickQrApp) {
                    if (!AdFreeBillingManager.isAdFree(this@AllpickQrApp)) {
                        AdManager.preloadInterstitial(this@AllpickQrApp)
                    }
                }
            } catch (_: Throwable) {
                // Never crash app startup if Play Services / WebView is unavailable
            }
        }
    }
}
