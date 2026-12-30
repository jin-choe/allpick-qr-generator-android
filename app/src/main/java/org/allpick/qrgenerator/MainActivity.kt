package org.allpick.qrgenerator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.material.button.MaterialButton
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var renderJob: Job? = null

    private lateinit var ivQrPreview: ImageView
    private lateinit var tvPayloadSummary: TextView
    private lateinit var tvHistoryTitle: TextView
    private lateinit var tvEmptyHistory: TextView
    private lateinit var historyContainer: LinearLayout
    private lateinit var crossPromoContainer: LinearLayout
    private lateinit var adBannerContainer: FrameLayout

    private lateinit var btnLanguage: MaterialButton
    private lateinit var btnRemoveAds: MaterialButton
    private lateinit var btnSize1024: MaterialButton
    private lateinit var btnSize2048: MaterialButton
    private lateinit var btnClearLogo: MaterialButton
    private lateinit var btnPickLogo: MaterialButton

    private lateinit var typeButtons: Map<QrType, MaterialButton>
    private lateinit var typePanels: Map<QrType, View>
    private lateinit var wifiSecButtons: Map<WifiSecurity, MaterialButton>
    private lateinit var presetButtons: Map<String, MaterialButton>
    private lateinit var dotButtons: Map<DotStyle, MaterialButton>
    private lateinit var eccButtons: Map<EccLevel, MaterialButton>

    private lateinit var etUrl: EditText
    private lateinit var etWifiSsid: EditText
    private lateinit var etWifiPassword: EditText
    private lateinit var cbWifiHidden: CheckBox
    private lateinit var etVcardName: EditText
    private lateinit var etVcardPhone: EditText
    private lateinit var etVcardEmail: EditText
    private lateinit var etVcardOrg: EditText
    private lateinit var etVcardTitle: EditText
    private lateinit var etVcardWebsite: EditText
    private lateinit var etPhoneNumber: EditText
    private lateinit var etSmsNumber: EditText
    private lateinit var etSmsBody: EditText
    private lateinit var etEmailTo: EditText
    private lateinit var etEmailSubject: EditText
    private lateinit var etEmailBody: EditText
    private lateinit var etPlainText: EditText
    private lateinit var etCenterBadge: EditText
    private lateinit var etBottomCaption: EditText

    private var activeType: QrType = QrType.URL
    private var wifiSecurity: WifiSecurity = WifiSecurity.WPA
    private var activePreset: ColorPreset = QrBitmapRenderer.PRESETS.first()
    private var activeDotStyle: DotStyle = DotStyle.ROUNDED
    private var activeEcc: EccLevel = EccLevel.M
    private var exportSizePx: Int = 1024
    private var centerLogoBitmap: Bitmap? = null
    private var currentPreviewBitmap: Bitmap? = null
    private var adView: AdView? = null
    private var bannerSetupPending: Boolean = false

    private val adFreeListener: (Boolean) -> Unit = { adFree ->
        if (!isFinishing && !isDestroyed) {
            applyAdFreeUi(adFree)
        }
    }

    // Android Photo Picker: zero READ_MEDIA_IMAGES permission needed on any API level
    private val pickLogoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        loadLogoFromUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        SystemBarsHelper.applyEdgeToEdge(
            activity = this,
            topBar = findViewById(R.id.topHeader),
            contentView = findViewById(R.id.mainScroll),
            bottomBar = findViewById(R.id.adBannerContainer),
            lightStatusBars = false,
            lightNavigationBars = true
        )

        bindViews()
        btnLanguage.text = LocaleHelper.getButtonLabel(this)
        wireControls()
        updateAllSelectionVisuals()
        renderHistoryList(QrHistoryStore.load(this))
        schedulePreviewRender(immediate = true)

        AdFreeBillingManager.initialize(this)
        AdFreeBillingManager.addListener(adFreeListener)
        applyAdFreeUi(AdFreeBillingManager.isAdFree(this))
        if (!AdFreeBillingManager.isAdFree(this)) {
            AdManager.preloadInterstitial(this)
        }
    }

    override fun onResume() {
        super.onResume()
        btnLanguage.text = LocaleHelper.getButtonLabel(this)
        applyAdFreeUi(AdFreeBillingManager.isAdFree(this))
        AdFreeBillingManager.refreshPurchases(this)
        adView?.resume()
    }

    override fun onPause() {
        adView?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        bannerSetupPending = false
        AdFreeBillingManager.removeListener(adFreeListener)
        adView?.destroy()
        adView = null
        uiScope.cancel()
        super.onDestroy()
    }

    private fun bindViews() {
        ivQrPreview = findViewById(R.id.ivQrPreview)
        tvPayloadSummary = findViewById(R.id.tvPayloadSummary)
        tvHistoryTitle = findViewById(R.id.tvHistoryTitle)
        tvEmptyHistory = findViewById(R.id.tvEmptyHistory)
        historyContainer = findViewById(R.id.historyContainer)
        crossPromoContainer = findViewById(R.id.crossPromoContainer)
        adBannerContainer = findViewById(R.id.adBannerContainer)

        btnLanguage = findViewById(R.id.btnLanguage)
        btnRemoveAds = findViewById(R.id.btnRemoveAds)
        btnSize1024 = findViewById(R.id.btnSize1024)
        btnSize2048 = findViewById(R.id.btnSize2048)
        btnPickLogo = findViewById(R.id.btnPickLogo)
        btnClearLogo = findViewById(R.id.btnClearLogo)

        typeButtons = mapOf(
            QrType.URL to findViewById(R.id.btnTypeUrl),
            QrType.WIFI to findViewById(R.id.btnTypeWifi),
            QrType.VCARD to findViewById(R.id.btnTypeVcard),
            QrType.PHONE to findViewById(R.id.btnTypePhone),
            QrType.SMS to findViewById(R.id.btnTypeSms),
            QrType.EMAIL to findViewById(R.id.btnTypeEmail),
            QrType.TEXT to findViewById(R.id.btnTypeText)
        )

        typePanels = mapOf(
            QrType.URL to findViewById(R.id.panelUrl),
            QrType.WIFI to findViewById(R.id.panelWifi),
            QrType.VCARD to findViewById(R.id.panelVcard),
            QrType.PHONE to findViewById(R.id.panelPhone),
            QrType.SMS to findViewById(R.id.panelSms),
            QrType.EMAIL to findViewById(R.id.panelEmail),
            QrType.TEXT to findViewById(R.id.panelText)
        )

        wifiSecButtons = mapOf(
            WifiSecurity.WPA to findViewById(R.id.btnWifiWpa),
            WifiSecurity.WEP to findViewById(R.id.btnWifiWep),
            WifiSecurity.NOPASS to findViewById(R.id.btnWifiOpen)
        )

        presetButtons = mapOf(
            "classic" to findViewById(R.id.btnPresetClassic),
            "indigo" to findViewById(R.id.btnPresetIndigo),
            "emerald" to findViewById(R.id.btnPresetEmerald),
            "rose" to findViewById(R.id.btnPresetRose),
            "violet" to findViewById(R.id.btnPresetViolet),
            "dark" to findViewById(R.id.btnPresetDark)
        )

        dotButtons = mapOf(
            DotStyle.SQUARE to findViewById(R.id.btnDotSquare),
            DotStyle.ROUNDED to findViewById(R.id.btnDotRounded),
            DotStyle.CIRCLE to findViewById(R.id.btnDotCircle)
        )

        eccButtons = mapOf(
            EccLevel.L to findViewById(R.id.btnEccL),
            EccLevel.M to findViewById(R.id.btnEccM),
            EccLevel.Q to findViewById(R.id.btnEccQ),
            EccLevel.H to findViewById(R.id.btnEccH)
        )

        etUrl = findViewById(R.id.etUrl)
        etWifiSsid = findViewById(R.id.etWifiSsid)
        etWifiPassword = findViewById(R.id.etWifiPassword)
        cbWifiHidden = findViewById(R.id.cbWifiHidden)
        etVcardName = findViewById(R.id.etVcardName)
        etVcardPhone = findViewById(R.id.etVcardPhone)
        etVcardEmail = findViewById(R.id.etVcardEmail)
        etVcardOrg = findViewById(R.id.etVcardOrg)
        etVcardTitle = findViewById(R.id.etVcardTitle)
        etVcardWebsite = findViewById(R.id.etVcardWebsite)
        etPhoneNumber = findViewById(R.id.etPhoneNumber)
        etSmsNumber = findViewById(R.id.etSmsNumber)
        etSmsBody = findViewById(R.id.etSmsBody)
        etEmailTo = findViewById(R.id.etEmailTo)
        etEmailSubject = findViewById(R.id.etEmailSubject)
        etEmailBody = findViewById(R.id.etEmailBody)
        etPlainText = findViewById(R.id.etPlainText)
        etCenterBadge = findViewById(R.id.etCenterBadge)
        etBottomCaption = findViewById(R.id.etBottomCaption)
    }

    private fun wireControls() {
        btnLanguage.setOnClickListener { LocaleHelper.showLanguageDialog(this) }
        btnRemoveAds.setOnClickListener { AdFreeDialog.show(this) }
        findViewById<MaterialButton>(R.id.btnScanQr).setOnClickListener { launchQrScanner() }
        findViewById<MaterialButton>(R.id.btnSavePng).setOnClickListener { saveQrPng() }
        findViewById<MaterialButton>(R.id.btnSharePng).setOnClickListener { shareQrPng() }
        findViewById<MaterialButton>(R.id.btnCopyPayload).setOnClickListener { copyCurrentPayload() }

        btnSize1024.setOnClickListener {
            exportSizePx = 1024
            updateAllSelectionVisuals()
        }
        btnSize2048.setOnClickListener {
            exportSizePx = 2048
            updateAllSelectionVisuals()
        }

        typeButtons.forEach { (type, btn) ->
            btn.setOnClickListener {
                activeType = type
                updateAllSelectionVisuals()
                schedulePreviewRender(immediate = true)
            }
        }

        wifiSecButtons.forEach { (sec, btn) ->
            btn.setOnClickListener {
                wifiSecurity = sec
                etWifiPassword.isEnabled = sec != WifiSecurity.NOPASS
                updateAllSelectionVisuals()
                schedulePreviewRender()
            }
        }

        cbWifiHidden.setOnCheckedChangeListener { _, _ -> schedulePreviewRender() }

        presetButtons.forEach { (id, btn) ->
            btn.setOnClickListener {
                activePreset = QrBitmapRenderer.PRESETS.firstOrNull { it.id == id }
                    ?: QrBitmapRenderer.PRESETS.first()
                updateAllSelectionVisuals()
                schedulePreviewRender(immediate = true)
            }
        }

        dotButtons.forEach { (style, btn) ->
            btn.setOnClickListener {
                activeDotStyle = style
                updateAllSelectionVisuals()
                schedulePreviewRender(immediate = true)
            }
        }

        eccButtons.forEach { (level, btn) ->
            btn.setOnClickListener {
                activeEcc = level
                updateAllSelectionVisuals()
                schedulePreviewRender(immediate = true)
            }
        }

        btnPickLogo.setOnClickListener {
            pickLogoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        btnClearLogo.setOnClickListener {
            centerLogoBitmap = null
            btnClearLogo.visibility = View.GONE
            btnPickLogo.text = getString(R.string.btn_pick_logo)
            schedulePreviewRender(immediate = true)
        }

        val liveWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                schedulePreviewRender()
            }
        }

        listOf(
            etUrl, etWifiSsid, etWifiPassword,
            etVcardName, etVcardPhone, etVcardEmail, etVcardOrg, etVcardTitle, etVcardWebsite,
            etPhoneNumber, etSmsNumber, etSmsBody,
            etEmailTo, etEmailSubject, etEmailBody,
            etPlainText, etCenterBadge, etBottomCaption
        ).forEach { it.addTextChangedListener(liveWatcher) }

        findViewById<TextView>(R.id.tvFooterInfo).setOnClickListener {
            openExternalUrl("https://tools.allpick.org/qr-generator/")
        }
        findViewById<TextView>(R.id.tvPrivacyLink).setOnClickListener {
            openExternalUrl("https://allpick.org/allpick-qr-generator-privacy-policy/")
        }
    }

    private fun updateAllSelectionVisuals() {
        typePanels.forEach { (type, panel) ->
            panel.visibility = if (type == activeType) View.VISIBLE else View.GONE
        }
        typeButtons.forEach { (type, btn) -> styleToggleButton(btn, type == activeType) }
        wifiSecButtons.forEach { (sec, btn) -> styleToggleButton(btn, sec == wifiSecurity) }
        presetButtons.forEach { (id, btn) -> styleToggleButton(btn, id == activePreset.id) }
        dotButtons.forEach { (style, btn) -> styleToggleButton(btn, style == activeDotStyle) }
        eccButtons.forEach { (level, btn) -> styleToggleButton(btn, level == activeEcc) }
        styleToggleButton(btnSize1024, exportSizePx == 1024)
        styleToggleButton(btnSize2048, exportSizePx == 2048)
    }

    private fun styleToggleButton(button: MaterialButton, selected: Boolean) {
        val indigo = ContextCompat.getColor(this, R.color.primary_indigo)
        val border = ContextCompat.getColor(this, R.color.border_subtle)
        val textSec = ContextCompat.getColor(this, R.color.text_secondary)

        if (selected) {
            button.backgroundTintList = ColorStateList.valueOf(indigo)
            button.setTextColor(Color.WHITE)
            button.strokeColor = ColorStateList.valueOf(indigo)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(Color.WHITE)
            button.setTextColor(textSec)
            button.strokeColor = ColorStateList.valueOf(border)
        }
    }

    fun buildCurrentPayload(): String {
        return when (activeType) {
            QrType.URL -> QrPayloadBuilder.buildUrl(etUrl.text.toString())
            QrType.WIFI -> QrPayloadBuilder.buildWifi(
                ssid = etWifiSsid.text.toString(),
                password = etWifiPassword.text.toString(),
                security = wifiSecurity,
                hidden = cbWifiHidden.isChecked
            )
            QrType.VCARD -> QrPayloadBuilder.buildVCard(
                name = etVcardName.text.toString(),
                phone = etVcardPhone.text.toString(),
                email = etVcardEmail.text.toString(),
                org = etVcardOrg.text.toString(),
                title = etVcardTitle.text.toString(),
                website = etVcardWebsite.text.toString()
            )
            QrType.PHONE -> QrPayloadBuilder.buildPhone(etPhoneNumber.text.toString())
            QrType.SMS -> QrPayloadBuilder.buildSms(
                etSmsNumber.text.toString(),
                etSmsBody.text.toString()
            )
            QrType.EMAIL -> QrPayloadBuilder.buildEmail(
                etEmailTo.text.toString(),
                etEmailSubject.text.toString(),
                etEmailBody.text.toString()
            )
            QrType.TEXT -> QrPayloadBuilder.buildText(etPlainText.text.toString())
        }
    }

    private fun buildCurrentTitle(payload: String): String {
        val caption = etBottomCaption.text.toString().trim()
        if (caption.isNotEmpty()) return caption
        return when (activeType) {
            QrType.URL -> payload.removePrefix("https://").removePrefix("http://").take(28)
            QrType.WIFI -> getString(
                R.string.title_wifi_format,
                etWifiSsid.text.toString().trim().ifEmpty { getString(R.string.default_wifi_network) }
            )
            QrType.VCARD -> getString(
                R.string.title_vcard_format,
                etVcardName.text.toString().trim().ifEmpty { getString(R.string.default_vcard_contact) }
            )
            QrType.PHONE -> getString(R.string.title_phone_format, etPhoneNumber.text.toString().trim())
            QrType.SMS -> getString(R.string.title_sms_format, etSmsNumber.text.toString().trim())
            QrType.EMAIL -> getString(R.string.title_email_format, etEmailTo.text.toString().trim())
            QrType.TEXT -> payload.take(28)
        }.ifBlank { activeType.localizedLabel(this) }
    }

    private fun buildRenderOptions(payload: String, sizePx: Int): QrRenderOptions {
        return QrRenderOptions(
            payload = payload,
            sizePx = sizePx,
            fgColor = Color.parseColor(activePreset.fgHex),
            bgColor = Color.parseColor(activePreset.bgHex),
            dotStyle = activeDotStyle,
            eccLevel = activeEcc,
            centerBadgeText = etCenterBadge.text.toString().trim(),
            centerLogoBitmap = centerLogoBitmap,
            bottomCaption = etBottomCaption.text.toString().trim()
        )
    }

    private fun schedulePreviewRender(immediate: Boolean = false) {
        renderJob?.cancel()
        val payload = buildCurrentPayload()
        val displayPayload = payload.ifBlank { "https://tools.allpick.org/qr-generator/" }
        val typeLabel = activeType.localizedLabel(this)
        tvPayloadSummary.text = if (payload.isBlank()) {
            getString(R.string.payload_preview_placeholder, typeLabel)
        } else {
            getString(R.string.payload_preview_format, typeLabel, displayPayload)
        }

        val options = buildRenderOptions(displayPayload, sizePx = 640)
        renderJob = uiScope.launch {
            if (!immediate) delay(120L)
            val bmp = withContext(Dispatchers.Default) {
                try {
                    QrBitmapRenderer.render(options)
                } catch (_: Throwable) {
                    null
                }
            }
            if (bmp != null) {
                currentPreviewBitmap = bmp
                ivQrPreview.setImageBitmap(bmp)
            }
        }
    }

    private fun saveQrPng() {
        val payload = buildCurrentPayload()
        if (payload.isBlank()) {
            Toast.makeText(this, getString(R.string.toast_enter_content_first), Toast.LENGTH_SHORT).show()
            return
        }
        AdManager.showBeforeAction(this) {
            performSaveQrPng(payload)
        }
    }

    private fun performSaveQrPng(payload: String) {
        if (isFinishing || isDestroyed) return
        val options = buildRenderOptions(payload, sizePx = exportSizePx)
        val historyItem = QrHistoryItem(
            id = System.currentTimeMillis(),
            type = activeType,
            title = buildCurrentTitle(payload),
            payload = payload,
            fgHex = activePreset.fgHex,
            bgHex = activePreset.bgHex,
            dotStyle = activeDotStyle,
            badge = options.centerBadgeText,
            caption = options.bottomCaption,
            createdAtMs = System.currentTimeMillis()
        )

        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                val fullBmp = QrBitmapRenderer.render(options)
                QrImageSaver.saveToGallery(this@MainActivity, fullBmp)
            }
            if (result.success) {
                val updated = QrHistoryStore.addOrUpdate(this@MainActivity, historyItem)
                renderHistoryList(updated)
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.toast_saved_gallery, exportSizePx),
                    Toast.LENGTH_LONG
                ).show()
                AdManager.showAfterSaveIfReady(this@MainActivity)
            } else {
                Toast.makeText(
                    this@MainActivity,
                    getString(
                        R.string.toast_save_failed,
                        result.error ?: getString(R.string.error_check_storage)
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun shareQrPng() {
        val payload = buildCurrentPayload()
        if (payload.isBlank()) {
            Toast.makeText(this, getString(R.string.toast_enter_content_share), Toast.LENGTH_SHORT).show()
            return
        }
        AdManager.showBeforeAction(this) {
            performShareQrPng(payload)
        }
    }

    private fun performShareQrPng(payload: String) {
        if (isFinishing || isDestroyed) return
        val options = buildRenderOptions(payload, sizePx = exportSizePx)
        uiScope.launch {
            val shareUri = withContext(Dispatchers.IO) {
                val fullBmp = QrBitmapRenderer.render(options)
                QrImageSaver.prepareShareUri(this@MainActivity, fullBmp)
            }
            if (shareUri == null) {
                Toast.makeText(this@MainActivity, getString(R.string.toast_share_create_failed), Toast.LENGTH_SHORT).show()
                return@launch
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                putExtra(Intent.EXTRA_TEXT, getString(R.string.share_text_default))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)))
        }
    }

    private fun copyCurrentPayload() {
        val payload = buildCurrentPayload()
        if (payload.isBlank()) {
            Toast.makeText(this, getString(R.string.toast_nothing_to_copy), Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Allpick QR", payload))
        Toast.makeText(this, getString(R.string.toast_copied_clipboard), Toast.LENGTH_SHORT).show()
    }

    private fun loadLogoFromUri(uri: Uri) {
        uiScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream) ?: return@use null
                        val maxSide = 256
                        val scale = minOf(
                            1f,
                            maxSide.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1)
                        )
                        if (scale < 1f) {
                            Bitmap.createScaledBitmap(
                                raw,
                                (raw.width * scale).toInt().coerceAtLeast(1),
                                (raw.height * scale).toInt().coerceAtLeast(1),
                                true
                            )
                        } else {
                            raw
                        }
                    }
                } catch (_: Throwable) {
                    null
                }
            }
            if (decoded != null) {
                centerLogoBitmap = decoded
                btnClearLogo.visibility = View.VISIBLE
                btnPickLogo.text = getString(R.string.btn_change_logo_applied)
                schedulePreviewRender(immediate = true)
                Toast.makeText(this@MainActivity, getString(R.string.toast_logo_applied), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@MainActivity, getString(R.string.toast_image_load_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun launchQrScanner() {
        AdManager.showBeforeAction(this) {
            performLaunchQrScanner()
        }
    }

    private fun performLaunchQrScanner() {
        if (isFinishing || isDestroyed) return
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        val scanner = GmsBarcodeScanning.getClient(this, options)
        scanner.startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    showScannedResultDialog(raw)
                    AdManager.showAfterSaveIfReady(this)
                } else {
                    Toast.makeText(this, getString(R.string.toast_scan_empty), Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener {
                Toast.makeText(
                    this,
                    getString(R.string.toast_scanner_preparing),
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun showScannedResultDialog(rawValue: String) {
        val isUrl = rawValue.startsWith("http://", ignoreCase = true) ||
            rawValue.startsWith("https://", ignoreCase = true)
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_scan_result_title)
            .setMessage(rawValue)
            .setPositiveButton(R.string.btn_copy) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Scanned QR", rawValue))
                Toast.makeText(this, getString(R.string.toast_scan_copied), Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(R.string.dialog_scan_create_qr) { _, _ ->
                if (isUrl) {
                    activeType = QrType.URL
                    etUrl.setText(rawValue)
                } else {
                    activeType = QrType.TEXT
                    etPlainText.setText(rawValue)
                }
                updateAllSelectionVisuals()
                schedulePreviewRender(immediate = true)
            }
        if (isUrl) {
            builder.setNegativeButton(R.string.dialog_scan_open_link) { _, _ ->
                openExternalUrl(rawValue)
            }
        } else {
            builder.setNegativeButton(R.string.action_close, null)
        }
        builder.show()
    }

    private fun renderHistoryList(items: List<QrHistoryItem>) {
        tvHistoryTitle.text = getString(R.string.history_title_format, items.size)
        tvEmptyHistory.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        historyContainer.removeAllViews()

        val dp = resources.displayMetrics.density
        for (item in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_input_box)
                setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (6 * dp).toInt()
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvTitle = TextView(this).apply {
                text = getString(
                    R.string.history_item_title_format,
                    item.type.localizedLabel(this@MainActivity),
                    item.title
                )
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                textSize = 13f
                maxLines = 1
            }
            val tvSub = TextView(this).apply {
                text = "${QrHistoryStore.formatTimestamp(item.createdAtMs)} · ${item.payload.take(44)}"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                textSize = 11f
                maxLines = 1
            }
            textCol.addView(tvTitle)
            textCol.addView(tvSub)

            textCol.setOnClickListener { restoreHistoryItem(item) }

            val btnDel = TextView(this).apply {
                text = getString(R.string.action_delete)
                setTextColor(Color.parseColor("#DC2626"))
                textSize = 12f
                setPadding((10 * dp).toInt(), (6 * dp).toInt(), (4 * dp).toInt(), (6 * dp).toInt())
                setOnClickListener {
                    val remaining = QrHistoryStore.delete(this@MainActivity, item.id)
                    renderHistoryList(remaining)
                }
            }

            row.addView(textCol)
            row.addView(btnDel)
            historyContainer.addView(row)
        }
    }

    private fun restoreHistoryItem(item: QrHistoryItem) {
        activePreset = QrBitmapRenderer.PRESETS.firstOrNull {
            it.fgHex.equals(item.fgHex, ignoreCase = true) && it.bgHex.equals(item.bgHex, ignoreCase = true)
        } ?: QrBitmapRenderer.PRESETS.first()
        activeDotStyle = item.dotStyle
        etCenterBadge.setText(item.badge)
        etBottomCaption.setText(item.caption)

        if (item.type == QrType.URL) {
            activeType = QrType.URL
            etUrl.setText(item.payload)
        } else {
            activeType = QrType.TEXT
            etPlainText.setText(item.payload)
        }
        updateAllSelectionVisuals()
        schedulePreviewRender(immediate = true)
        Toast.makeText(this, getString(R.string.toast_history_restored), Toast.LENGTH_SHORT).show()
    }

    private fun applyAdFreeUi(adFree: Boolean) {
        if (adFree) {
            val emerald = ContextCompat.getColor(this, R.color.accent_emerald)
            btnRemoveAds.text = getString(R.string.btn_remove_ads_active)
            btnRemoveAds.setTextColor(emerald)
            btnRemoveAds.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#ECFDF5"))
            btnRemoveAds.strokeColor = ColorStateList.valueOf(emerald)

            bannerSetupPending = false
            adView?.destroy()
            adView = null
            adBannerContainer.removeAllViews()
            adBannerContainer.visibility = View.GONE
            crossPromoContainer.removeAllViews()
            crossPromoContainer.visibility = View.GONE
        } else {
            val indigo = ContextCompat.getColor(this, R.color.primary_indigo)
            btnRemoveAds.text = getString(R.string.btn_remove_ads)
            btnRemoveAds.setTextColor(indigo)
            btnRemoveAds.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EEF2FF"))
            btnRemoveAds.strokeColor = ColorStateList.valueOf(indigo)

            adBannerContainer.visibility = View.VISIBLE
            if (adView == null && !bannerSetupPending) {
                setupBannerAd()
            }
            if (crossPromoContainer.childCount == 0) {
                AllpickCrossPromo.attach(this, crossPromoContainer)
            } else {
                crossPromoContainer.visibility = View.VISIBLE
            }
        }
        ViewCompat.requestApplyInsets(window.decorView)
    }

    private fun setupBannerAd() {
        if (AdFreeBillingManager.isAdFree(this) ||
            BuildConfig.ADMOB_BANNER_ID.isBlank() ||
            adView != null ||
            bannerSetupPending
        ) return
        bannerSetupPending = true
        adBannerContainer.post {
            bannerSetupPending = false
            if (isFinishing || isDestroyed || AdFreeBillingManager.isAdFree(this) || adView != null) {
                return@post
            }
            try {
                val adWidthPx = (adBannerContainer.width - adBannerContainer.paddingLeft - adBannerContainer.paddingRight)
                    .takeIf { it > 0 }
                    ?: resources.displayMetrics.widthPixels
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val adWidthDp = (adWidthPx / density).toInt().coerceAtLeast(320)
                val adSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, adWidthDp)

                adView?.destroy()
                val view = AdView(this).apply {
                    adUnitId = BuildConfig.ADMOB_BANNER_ID
                    setAdSize(adSize)
                }
                adBannerContainer.removeAllViews()
                adBannerContainer.addView(view)
                view.loadAd(AdRequest.Builder().build())
                adView = view
            } catch (_: Throwable) {
                // Keep UI resilient in offline or test environments
            }
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
            Toast.makeText(this, getString(R.string.toast_cannot_open_browser), Toast.LENGTH_SHORT).show()
        }
    }
}
