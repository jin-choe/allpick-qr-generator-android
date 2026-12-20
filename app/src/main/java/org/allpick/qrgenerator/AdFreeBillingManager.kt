package org.allpick.qrgenerator

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Manages the unified Allpick Ad-Free subscription via Google Play Billing 7.1.1.
 * Product ID: "allpick_ad_free" with base plans "monthly" and "yearly".
 */
object AdFreeBillingManager {

    const val PRODUCT_ID_AD_FREE = "allpick_ad_free"
    const val BASE_PLAN_MONTHLY = "monthly"
    const val BASE_PLAN_YEARLY = "yearly"

    private const val PREFS_NAME = "allpick_billing_prefs"
    private const val KEY_IS_AD_FREE = "is_ad_free"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(Boolean) -> Unit>()
    private val pendingConnections = CopyOnWriteArrayList<(Boolean) -> Unit>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var billingClient: BillingClient? = null

    @Volatile
    private var productDetails: ProductDetails? = null

    @Volatile
    private var isConnecting = false

    @Volatile
    private var pendingMessageCallback: ((String) -> Unit)? = null

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        val ctx = appContext ?: return@PurchasesUpdatedListener
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    val activated = handlePurchases(ctx, purchases)
                    if (activated) {
                        val msg = ctx.getString(R.string.ad_free_activated)
                        deliverMessage(msg)
                    }
                } else {
                    refreshPurchases(ctx)
                }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                refreshPurchases(ctx)
                deliverMessage(ctx.getString(R.string.ad_free_already_active))
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                pendingMessageCallback = null
            }
            else -> {
                deliverMessage(ctx.getString(R.string.billing_not_ready))
            }
        }
    }

    private fun isRobolectric(): Boolean {
        return (Build.FINGERPRINT ?: "").contains("robolectric", ignoreCase = true)
    }

    fun isAdFree(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_IS_AD_FREE, false)
    }

    internal fun setAdFree(context: Context, adFree: Boolean) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = prefs.getBoolean(KEY_IS_AD_FREE, false)
        prefs.edit().putBoolean(KEY_IS_AD_FREE, adFree).apply()
        if (previous != adFree) {
            notifyListeners(adFree)
        }
    }

    fun addListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (isRobolectric()) return

        synchronized(this) {
            if (billingClient == null) {
                try {
                    val pendingParams = PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .enablePrepaidPlans()
                        .build()
                    billingClient = BillingClient.newBuilder(appCtx)
                        .setListener(purchasesUpdatedListener)
                        .enablePendingPurchases(pendingParams)
                        .build()
                } catch (_: Throwable) {
                    billingClient = null
                    return
                }
            }
        }
        connectIfNeeded()
    }

    fun refreshPurchases(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (isRobolectric()) {
            val current = isAdFree(appCtx)
            if (onComplete != null) {
                mainHandler.post { onComplete(current) }
            }
            return
        }

        initialize(appCtx)
        val client = billingClient
        if (client == null || !client.isReady) {
            connectIfNeeded { ready ->
                if (ready) {
                    queryProductDetails()
                    queryActivePurchases(appCtx, onComplete)
                } else if (onComplete != null) {
                    mainHandler.post { onComplete(isAdFree(appCtx)) }
                }
            }
            return
        }

        if (productDetails == null) {
            queryProductDetails()
        }
        queryActivePurchases(appCtx, onComplete)
    }

    fun getFormattedPrice(context: Context, basePlanId: String): String {
        val offer = findOffer(basePlanId)
        val livePrice = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice
        return when (basePlanId) {
            BASE_PLAN_YEARLY -> {
                if (!livePrice.isNullOrBlank()) {
                    context.getString(R.string.ad_free_price_yearly_format, livePrice)
                } else {
                    context.getString(R.string.ad_free_price_yearly_default)
                }
            }
            else -> {
                if (!livePrice.isNullOrBlank()) {
                    context.getString(R.string.ad_free_price_monthly_format, livePrice)
                } else {
                    context.getString(R.string.ad_free_price_monthly_default)
                }
            }
        }
    }

    fun launchSubscription(
        activity: Activity,
        basePlanId: String,
        onMessage: (String) -> Unit
    ) {
        val appCtx = activity.applicationContext
        appContext = appCtx

        if (isAdFree(appCtx)) {
            onMessage(activity.getString(R.string.ad_free_already_active))
            return
        }

        if (isRobolectric()) {
            onMessage(activity.getString(R.string.billing_not_ready))
            return
        }

        initialize(appCtx)
        val client = billingClient
        val details = productDetails
        val offerToken = findOffer(basePlanId)?.offerToken

        if (client == null || !client.isReady || details == null || offerToken.isNullOrBlank()) {
            connectIfNeeded { ready ->
                if (ready) {
                    queryProductDetails()
                    queryActivePurchases(appCtx)
                }
            }
            onMessage(activity.getString(R.string.billing_not_ready))
            return
        }

        try {
            pendingMessageCallback = onMessage
            val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
                .setOfferToken(offerToken)
                .build()
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParams))
                .build()
            val result = client.launchBillingFlow(activity, flowParams)
            if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                pendingMessageCallback = null
                refreshPurchases(appCtx)
                onMessage(activity.getString(R.string.ad_free_already_active))
            } else if (result.responseCode != BillingClient.BillingResponseCode.OK &&
                result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED
            ) {
                pendingMessageCallback = null
                onMessage(activity.getString(R.string.billing_not_ready))
            }
        } catch (_: Throwable) {
            pendingMessageCallback = null
            onMessage(activity.getString(R.string.billing_not_ready))
        }
    }

    private fun findOffer(basePlanId: String): ProductDetails.SubscriptionOfferDetails? {
        val offers = productDetails?.subscriptionOfferDetails ?: return null
        return offers.firstOrNull { it.basePlanId == basePlanId && it.offerId == null }
            ?: offers.firstOrNull { it.basePlanId == basePlanId }
    }

    private fun connectIfNeeded(onConnected: ((Boolean) -> Unit)? = null) {
        val client = billingClient ?: run {
            onConnected?.invoke(false)
            return
        }
        if (client.isReady) {
            onConnected?.invoke(true)
            return
        }
        if (onConnected != null) {
            pendingConnections.add(onConnected)
        }
        if (isConnecting) {
            return
        }
        isConnecting = true
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    isConnecting = false
                    val ok = billingResult.responseCode == BillingClient.BillingResponseCode.OK
                    if (ok) {
                        queryProductDetails()
                        appContext?.let { queryActivePurchases(it) }
                    }
                    val callbacks = pendingConnections.toList()
                    pendingConnections.clear()
                    for (cb in callbacks) {
                        cb(ok)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    isConnecting = false
                }
            })
        } catch (_: Throwable) {
            isConnecting = false
            val callbacks = pendingConnections.toList()
            pendingConnections.clear()
            for (cb in callbacks) {
                cb(false)
            }
        }
    }

    private fun queryProductDetails() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_ID_AD_FREE)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val productDetailsList = queryResult.productDetailsList
                productDetails = productDetailsList.firstOrNull { it.productId == PRODUCT_ID_AD_FREE }
                    ?: productDetailsList.firstOrNull()
            }
        }
    }

    private fun queryActivePurchases(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        val client = billingClient ?: run {
            if (onComplete != null) {
                mainHandler.post { onComplete(isAdFree(context)) }
            }
            return
        }
        if (!client.isReady) {
            if (onComplete != null) {
                mainHandler.post { onComplete(isAdFree(context)) }
            }
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val active = handlePurchases(context, purchases)
                if (onComplete != null) {
                    mainHandler.post { onComplete(active) }
                }
            } else if (onComplete != null) {
                val cached = isAdFree(context)
                mainHandler.post { onComplete(cached) }
            }
        }
    }

    private fun handlePurchases(context: Context, purchases: List<Purchase>): Boolean {
        val client = billingClient
        var hasActiveSub = false

        for (purchase in purchases) {
            val matchesProduct = purchase.products.contains(PRODUCT_ID_AD_FREE)
            if (matchesProduct && purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                hasActiveSub = true
                if (!purchase.isAcknowledged && client != null && client.isReady) {
                    val ackParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(purchase.purchaseToken)
                        .build()
                    client.acknowledgePurchase(ackParams) { _ -> }
                }
            }
        }

        setAdFree(context, hasActiveSub)
        return hasActiveSub
    }

    private fun notifyListeners(adFree: Boolean) {
        mainHandler.post {
            for (listener in listeners) {
                try {
                    listener(adFree)
                } catch (_: Throwable) {
                    // Ignore listener errors so other listeners still receive updates
                }
            }
        }
    }

    private fun deliverMessage(message: String) {
        val callback = pendingMessageCallback
        pendingMessageCallback = null
        if (callback != null) {
            mainHandler.post { callback(message) }
        }
    }
}
