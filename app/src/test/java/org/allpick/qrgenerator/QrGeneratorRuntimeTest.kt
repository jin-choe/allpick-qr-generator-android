package org.allpick.qrgenerator

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.Insets
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.Purchase
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class QrGeneratorRuntimeTest {

    @Test
    fun manifest_hasAdMobAndZeroSensitivePermissions() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pm = ctx.packageManager
        val pkgInfo = pm.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()

        assertTrue("AD_ID permission must be declared", perms.contains("com.google.android.gms.permission.AD_ID"))
        assertTrue("BILLING permission must be declared", perms.contains("com.android.vending.BILLING"))
        assertTrue("INTERNET permission must be declared", perms.contains(android.Manifest.permission.INTERNET))

        // Zero sensitive permissions required!
        val forbidden = listOf(
            "android.permission.CAMERA",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.BIND_ACCESSIBILITY_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION",
            "android.permission.RECORD_AUDIO"
        )
        for (p in forbidden) {
            assertFalse("Sensitive permission must NOT be declared: $p", perms.contains(p))
        }

        val appInfo = pm.getApplicationInfo(ctx.packageName, PackageManager.GET_META_DATA)
        val appId = appInfo.metaData?.getString("com.google.android.gms.ads.APPLICATION_ID").orEmpty()
        assertTrue("AdMob APPLICATION_ID meta-data must start with ca-app-pub-", appId.startsWith("ca-app-pub-"))
    }

    @Test
    fun payloadBuilder_formatsAll7TypesAccurately() {
        assertEquals("https://allpick.org", QrPayloadBuilder.buildUrl("allpick.org"))
        assertEquals("https://tools.allpick.org/qr-generator/", QrPayloadBuilder.buildUrl("https://tools.allpick.org/qr-generator/"))

        assertEquals(
            "WIFI:T:WPA;S:Cafe\\;WiFi;P:pass\\:1234;H:true;;",
            QrPayloadBuilder.buildWifi("Cafe;WiFi", "pass:1234", WifiSecurity.WPA, hidden = true)
        )
        assertEquals(
            "WIFI:T:nopass;S:OpenNet;P:;H:false;;",
            QrPayloadBuilder.buildWifi("OpenNet", "ignored", WifiSecurity.NOPASS, hidden = false)
        )

        val vcard = QrPayloadBuilder.buildVCard("홍길동", "010-1234-5678", "test@allpick.org", "Allpick", "대표", "allpick.org")
        assertTrue(vcard.contains("BEGIN:VCARD"))
        assertTrue(vcard.contains("FN:홍길동"))
        assertTrue(vcard.contains("TEL;TYPE=CELL:010-1234-5678"))
        assertTrue(vcard.contains("URL:https://allpick.org"))
        assertTrue(vcard.endsWith("END:VCARD"))

        assertEquals("tel:010-1111-2222", QrPayloadBuilder.buildPhone("010-1111-2222"))
        assertEquals("SMSTO:010-1111-2222:안녕하세요", QrPayloadBuilder.buildSms("010-1111-2222", "안녕하세요"))
        assertEquals(
            "mailto:hi@allpick.org?subject=Hello%20QR",
            QrPayloadBuilder.buildEmail("hi@allpick.org", "Hello QR", "")
        )
        assertEquals("무료 QR 코드", QrPayloadBuilder.buildText("  무료 QR 코드  "))
    }

    @Test
    fun renderer_roundtripDecodesExactPayload_plainAndBranded() {
        val urlPayload = "https://tools.allpick.org/qr-generator/"
        val plainBmp = QrBitmapRenderer.render(
            QrRenderOptions(
                payload = urlPayload,
                sizePx = 512,
                fgColor = Color.parseColor("#0F172A"),
                bgColor = Color.WHITE,
                dotStyle = DotStyle.SQUARE,
                eccLevel = EccLevel.M
            )
        )
        assertEquals(512, plainBmp.width)
        assertEquals(512, plainBmp.height)
        assertEquals(urlPayload, decodeQrBitmap(plainBmp))

        val wifiPayload = QrPayloadBuilder.buildWifi("AllpickGuest", "allpick2026", WifiSecurity.WPA, false)
        val brandedBmp = QrBitmapRenderer.render(
            QrRenderOptions(
                payload = wifiPayload,
                sizePx = 640,
                fgColor = Color.parseColor("#3730A3"),
                bgColor = Color.WHITE,
                dotStyle = DotStyle.ROUNDED,
                eccLevel = EccLevel.M,
                centerBadgeText = "Wi-Fi",
                bottomCaption = "무료 와이파이 연결"
            )
        )
        assertTrue("Bottom caption must expand height", brandedBmp.height > brandedBmp.width)
        // Crop top QR square and verify ZXing still decodes it cleanly with center badge!
        val qrSquare = Bitmap.createBitmap(brandedBmp, 0, 0, brandedBmp.width, brandedBmp.width)
        assertEquals(wifiPayload, decodeQrBitmap(qrSquare))
    }

    @Test
    fun mainActivity_launchesWith130FontScale_zeroButtonClipping() {
        RuntimeEnvironment.setFontScale(1.3f)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY)
        root.measure(widthSpec, heightSpec)
        root.layout(0, 0, 720, 1600)

        val buttons = mutableListOf<Button>()
        collectButtons(root, buttons)
        assertTrue("Expected interactive buttons on screen", buttons.size >= 15)

        for (btn in buttons) {
            if (!btn.isShown) continue
            val textHeight = btn.paint.fontMetricsInt.let { it.descent - it.ascent }
            val availableHeight = btn.measuredHeight - btn.compoundPaddingTop - btn.compoundPaddingBottom
            assertTrue(
                "Button '${btn.text}' vertically clips at 1.3x fontScale (avail=$availableHeight, text=$textHeight)",
                availableHeight >= textHeight - 2
            )
        }

        // Switch to Wi-Fi tab and verify panel toggles cleanly
        activity.findViewById<View>(R.id.btnTypeWifi).performClick()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.panelWifi).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.panelUrl).visibility)

        val btnRemoveAds = activity.findViewById<Button>(R.id.btnRemoveAds)
        assertNotNull("btnRemoveAds must exist", btnRemoveAds)
        assertEquals(View.VISIBLE, btnRemoveAds.visibility)

        val preview = activity.findViewById<ImageView>(R.id.ivQrPreview)
        assertNotNull(preview)
    }

    @Test
    fun allTenLocales_loadStringsAndLaunchMainActivityCleanly() {
        assertEquals(
            listOf("en", "ko", "zh", "ja", "hi", "ru", "es", "pt", "vi", "th"),
            LocaleHelper.SUPPORTED_LANGUAGES.map { it.tag }
        )
        assertEquals("ko", LocaleHelper.normalizeTag("ko-KR"))
        assertEquals("zh", LocaleHelper.normalizeTag("zh-Hans-CN"))
        assertEquals("ja", LocaleHelper.normalizeTag("ja-JP"))
        assertEquals("hi", LocaleHelper.normalizeTag("hi-IN"))
        assertEquals("ru", LocaleHelper.normalizeTag("ru-RU"))
        assertEquals("es", LocaleHelper.normalizeTag("es-ES"))
        assertEquals("pt", LocaleHelper.normalizeTag("pt-BR"))
        assertEquals("vi", LocaleHelper.normalizeTag("vi-VN"))
        assertEquals("th", LocaleHelper.normalizeTag("th-TH"))
        assertEquals("en", LocaleHelper.normalizeTag("fr-FR"))

        val localeChecks = listOf(
            Triple("en", "🌐 EN", "Save PNG"),
            Triple("ko", "🌐 KO", "PNG 저장"),
            Triple("zh", "🌐 中文", "保存 PNG"),
            Triple("ja", "🌐 日本語", "PNG保存"),
            Triple("hi", "🌐 हिन्दी", "PNG सेव"),
            Triple("ru", "🌐 RU", "Сохранить PNG"),
            Triple("es", "🌐 ES", "Guardar PNG"),
            Triple("pt", "🌐 PT", "Salvar PNG"),
            Triple("vi", "🌐 VI", "Lưu PNG"),
            Triple("th", "🌐 ไทย", "บันทึก PNG")
        )

        val baseCtx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val seenAppNames = mutableSetOf<String>()

        try {
            for ((tag, expectedLangBtn, expectedSaveBtn) in localeChecks) {
                val cfg = Configuration(baseCtx.resources.configuration)
                cfg.setLocale(Locale.forLanguageTag(tag))
                val localizedCtx = baseCtx.createConfigurationContext(cfg)

                val appName = localizedCtx.getString(R.string.app_name)
                assertTrue("app_name blank for $tag", appName.isNotBlank())
                seenAppNames.add(appName)

                // Verify formatted strings format cleanly in every locale
                assertTrue(localizedCtx.getString(R.string.history_title_format, 3).contains("3"))
                assertTrue(localizedCtx.getString(R.string.history_item_title_format, "URL", "Example").contains("Example"))
                assertTrue(localizedCtx.getString(R.string.payload_preview_placeholder, "URL").contains("URL"))
                assertTrue(localizedCtx.getString(R.string.payload_preview_format, "URL", "https://allpick.org").contains("allpick.org"))
                assertTrue(localizedCtx.getString(R.string.toast_saved_gallery, 1024).contains("1024"))
                assertTrue(localizedCtx.getString(R.string.toast_save_failed, "disk full").contains("disk full"))
                assertTrue(localizedCtx.getString(R.string.title_wifi_format, "Guest").contains("Guest"))
                assertTrue(localizedCtx.getString(R.string.cross_promo_title).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.btn_remove_ads).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.ad_free_dialog_title).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.billing_not_ready).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.billing_purchase_pending).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.billing_purchase_failed).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.btn_manage_subscription).isNotBlank())
                assertTrue(localizedCtx.getString(R.string.ad_free_price_monthly_format, "₩5,000").contains("5,000"))
                assertTrue(localizedCtx.getString(R.string.ad_free_price_yearly_format, "₩30,000").contains("30,000"))

                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
                RuntimeEnvironment.setQualifiers("$tag-w360dp-h800dp-xhdpi")

                val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
                val btnLang = activity.findViewById<Button>(R.id.btnLanguage)
                val btnSave = activity.findViewById<Button>(R.id.btnSavePng)
                val btnRemoveAds = activity.findViewById<Button>(R.id.btnRemoveAds)
                assertNotNull("btnLanguage must exist for $tag", btnLang)
                assertNotNull("btnRemoveAds must exist for $tag", btnRemoveAds)
                assertEquals("Language button label mismatch for $tag", expectedLangBtn, btnLang.text.toString())
                assertEquals("Save button label mismatch for $tag", expectedSaveBtn, btnSave.text.toString())
                assertTrue("btnRemoveAds text blank for $tag", btnRemoveAds.text.isNotBlank())
            }
            assertEquals("All 10 locales should provide distinct app_name translations", 10, seenAppNames.size)
        } finally {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            RuntimeEnvironment.setQualifiers("en-w360dp-h800dp-xhdpi")
        }
    }

    @Test
    fun systemBarsHelper_appliesWindowInsetsWithoutCompounding() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val topHeader = activity.findViewById<View>(R.id.topHeader)
        val mainScroll = activity.findViewById<View>(R.id.mainScroll)
        val adBanner = activity.findViewById<View>(R.id.adBannerContainer)

        val zeroInsets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
            .build()
        ViewCompat.dispatchApplyWindowInsets(topHeader, zeroInsets)
        ViewCompat.dispatchApplyWindowInsets(mainScroll, zeroInsets)
        ViewCompat.dispatchApplyWindowInsets(adBanner, zeroInsets)

        val initialHeaderTop = topHeader.paddingTop
        val initialHeaderLeft = topHeader.paddingLeft
        val initialHeaderRight = topHeader.paddingRight
        val initialScrollLeft = mainScroll.paddingLeft
        val initialScrollRight = mainScroll.paddingRight
        val initialScrollBottom = mainScroll.paddingBottom
        val initialBannerLeft = adBanner.paddingLeft
        val initialBannerRight = adBanner.paddingRight
        val initialBannerBottom = adBanner.paddingBottom

        val simulatedInsets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(12, 64, 16, 48))
            .build()

        // Dispatch multiple times to ensure padding never compounds
        repeat(3) {
            ViewCompat.dispatchApplyWindowInsets(topHeader, simulatedInsets)
            ViewCompat.dispatchApplyWindowInsets(mainScroll, simulatedInsets)
            ViewCompat.dispatchApplyWindowInsets(adBanner, simulatedInsets)
        }

        assertEquals(initialHeaderTop + 64, topHeader.paddingTop)
        assertEquals(initialHeaderLeft + 12, topHeader.paddingLeft)
        assertEquals(initialHeaderRight + 16, topHeader.paddingRight)

        assertEquals(initialScrollLeft + 12, mainScroll.paddingLeft)
        assertEquals(initialScrollRight + 16, mainScroll.paddingRight)
        assertEquals(initialScrollBottom, mainScroll.paddingBottom)

        assertEquals(initialBannerLeft + 12, adBanner.paddingLeft)
        assertEquals(initialBannerRight + 16, adBanner.paddingRight)
        assertEquals(initialBannerBottom + 48, adBanner.paddingBottom)
    }

    @Test
    fun adFreeBilling_constantsPersistenceAndUiToggleWorkCleanly() {
        assertEquals("allpick_ad_free", AdFreeBillingManager.PRODUCT_ID_AD_FREE)
        assertEquals("monthly", AdFreeBillingManager.BASE_PLAN_MONTHLY)
        assertEquals("yearly", AdFreeBillingManager.BASE_PLAN_YEARLY)

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        try {
            AdFreeBillingManager.setAdFree(ctx, false)
            assertFalse(AdFreeBillingManager.isAdFree(ctx))

            val defaultActivity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            val defaultBanner = defaultActivity.findViewById<View>(R.id.adBannerContainer)
            val defaultBtn = defaultActivity.findViewById<Button>(R.id.btnRemoveAds)
            assertEquals(View.VISIBLE, defaultBanner.visibility)
            assertEquals(defaultActivity.getString(R.string.btn_remove_ads), defaultBtn.text.toString())

            // Pre-use interstitial immediately proceeds once in Robolectric
            val proceedCount = AtomicInteger(0)
            AdManager.showBeforeAction(defaultActivity) {
                proceedCount.incrementAndGet()
            }
            assertEquals(1, proceedCount.get())

            // Dialog opens cleanly in Robolectric
            AdFreeDialog.show(defaultActivity)

            // Verify SharedPreferences persistence & immediate ad-free UI update
            AdFreeBillingManager.setAdFree(ctx, true)
            assertTrue(AdFreeBillingManager.isAdFree(ctx))
            val prefs = ctx.getSharedPreferences("allpick_billing_prefs", Context.MODE_PRIVATE)
            assertTrue(prefs.getBoolean("is_ad_free", false))

            val adFreeActivity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            assertEquals(View.GONE, adFreeActivity.findViewById<View>(R.id.adBannerContainer).visibility)
            assertEquals(
                adFreeActivity.getString(R.string.btn_remove_ads_active),
                adFreeActivity.findViewById<Button>(R.id.btnRemoveAds).text.toString()
            )
        } finally {
            AdFreeBillingManager.setAdFree(ctx, false)
        }
    }

    @Test
    fun billing8_purchasePendingRevocationEdgeToEdgeAndDialogWorkEndToEnd() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val promoJson = """
            {
              "apps": [
                {"packageId": "org.allpick.arruler", "name": "AR Ruler", "subtitle": "Free", "badge": "Allpick", "live": true}
              ]
            }
        """.trimIndent()
        ctx.getSharedPreferences("allpick_cross_promo", Context.MODE_PRIVATE)
            .edit().putString("catalog_json_v1", promoJson).commit()

        try {
            AdFreeBillingManager.setAdFree(ctx, false)
            val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
            val banner = activity.findViewById<View>(R.id.adBannerContainer)
            val crossPromo = activity.findViewById<View>(R.id.crossPromoContainer)
            val mainScroll = activity.findViewById<View>(R.id.mainScroll)
            assertEquals(View.VISIBLE, banner.visibility)
            assertEquals(View.VISIBLE, crossPromo.visibility)

            val zeroInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
                .build()
            ViewCompat.dispatchApplyWindowInsets(mainScroll, zeroInsets)
            val baseScrollBottom = mainScroll.paddingBottom

            // 1. PENDING purchase JSON (purchaseState: 4) MUST NOT unlock Ad-Free
            val pendingPurchase = Purchase(
                """{"orderId":"GPA.0001","packageName":"org.allpick.qrgenerator","productId":"allpick_ad_free","productIds":["allpick_ad_free"],"purchaseTime":1700000000000,"purchaseState":4,"purchaseToken":"tok_pending","acknowledged":false}""",
                "sig"
            )
            var pendingMsg: String? = null
            AdFreeBillingManager.handlePurchasesUpdatedForTest(
                activity,
                BillingClient.BillingResponseCode.OK,
                listOf(pendingPurchase)
            ) { pendingMsg = it }
            assertFalse(AdFreeBillingManager.isAdFree(activity))
            assertEquals(activity.getString(R.string.billing_purchase_pending), pendingMsg)
            assertEquals(View.VISIBLE, banner.visibility)

            // 2. Dialog renders cleanly in FREE state (no manage button, cards enabled)
            val freeDialog = AdFreeDialog.showDialog(activity)
            assertNotNull(freeDialog)
            val freeDecor = freeDialog!!.window!!.decorView
            assertTrue(freeDecor.findViewWithTag<View>(AdFreeDialog.TAG_MONTHLY_CARD).isEnabled)
            assertTrue(freeDecor.findViewWithTag<View>(AdFreeDialog.TAG_YEARLY_CARD).isEnabled)
            assertEquals(null, freeDecor.findViewWithTag<View>(AdFreeDialog.TAG_MANAGE_SUBSCRIPTION))
            freeDialog.dismiss()

            // 3. PURCHASED JSON (purchaseState: 0) unlocks Ad-Free, hides banner & cross-promo, moves bottom inset to scroll
            val activePurchase = Purchase(
                """{"orderId":"GPA.0002","packageName":"org.allpick.qrgenerator","productId":"allpick_ad_free","productIds":["allpick_ad_free"],"purchaseTime":1700000001000,"purchaseState":0,"purchaseToken":"tok_active","acknowledged":true}""",
                "sig"
            )
            var successMsg: String? = null
            AdFreeBillingManager.handlePurchasesUpdatedForTest(
                activity,
                BillingClient.BillingResponseCode.OK,
                listOf(activePurchase)
            ) { successMsg = it }
            assertTrue(AdFreeBillingManager.isAdFree(activity))
            assertEquals(activity.getString(R.string.billing_purchase_success), successMsg)
            assertEquals(View.GONE, banner.visibility)
            assertEquals(View.GONE, crossPromo.visibility)

            val navInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 64, 0, 56))
                .build()
            ViewCompat.dispatchApplyWindowInsets(mainScroll, navInsets)
            assertEquals(baseScrollBottom + 56, mainScroll.paddingBottom)

            val proceedCount = AtomicInteger(0)
            AdManager.showBeforeAction(activity) { proceedCount.incrementAndGet() }
            assertEquals(1, proceedCount.get())

            // 4. Dialog renders cleanly in SUBSCRIBED state (cards disabled, manage button shown)
            val activeDialog = AdFreeDialog.showDialog(activity)
            assertNotNull(activeDialog)
            val activeDecor = activeDialog!!.window!!.decorView
            assertFalse(activeDecor.findViewWithTag<View>(AdFreeDialog.TAG_MONTHLY_CARD).isEnabled)
            assertFalse(activeDecor.findViewWithTag<View>(AdFreeDialog.TAG_YEARLY_CARD).isEnabled)
            val manageBtn = activeDecor.findViewWithTag<Button>(AdFreeDialog.TAG_MANAGE_SUBSCRIPTION)
            assertNotNull(manageBtn)
            assertEquals(activity.getString(R.string.btn_manage_subscription), manageBtn.text.toString())
            activeDialog.dismiss()

            // 5. Query error (!OK) preserves cached true entitlement
            AdFreeBillingManager.applyQueriedPurchasesForTest(
                activity,
                BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
                emptyList()
            )
            assertTrue(AdFreeBillingManager.isAdFree(activity))
            assertEquals(View.GONE, banner.visibility)

            // 6. Query OK with empty list revokes entitlement and restores banner + cross-promo
            AdFreeBillingManager.applyQueriedPurchasesForTest(
                activity,
                BillingClient.BillingResponseCode.OK,
                emptyList()
            )
            assertFalse(AdFreeBillingManager.isAdFree(activity))
            assertEquals(View.VISIBLE, banner.visibility)
            assertEquals(View.VISIBLE, crossPromo.visibility)
        } finally {
            AdFreeBillingManager.setAdFree(ctx, false)
            ctx.getSharedPreferences("allpick_cross_promo", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun collectButtons(view: View, out: MutableList<Button>) {
        if (view is Button) {
            out.add(view)
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectButtons(view.getChildAt(i), out)
            }
        }
    }

    private fun decodeQrBitmap(bmp: Bitmap): String {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf(
            DecodeHintType.CHARACTER_SET to "UTF-8",
            DecodeHintType.TRY_HARDER to true
        )
        return MultiFormatReader().decode(binary, hints).text
    }
}
