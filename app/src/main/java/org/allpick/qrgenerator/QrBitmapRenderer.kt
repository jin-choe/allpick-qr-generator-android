package org.allpick.qrgenerator

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

enum class DotStyle(val code: String, val label: String) {
    SQUARE("square", "Square"),
    ROUNDED("rounded", "Rounded"),
    CIRCLE("circle", "Circle");

    companion object {
        fun fromCode(code: String?): DotStyle =
            entries.firstOrNull { it.code == code } ?: ROUNDED
    }
}

enum class EccLevel(val code: String, val zxing: ErrorCorrectionLevel) {
    L("L", ErrorCorrectionLevel.L),
    M("M", ErrorCorrectionLevel.M),
    Q("Q", ErrorCorrectionLevel.Q),
    H("H", ErrorCorrectionLevel.H);

    companion object {
        fun fromCode(code: String?): EccLevel =
            entries.firstOrNull { it.code == code } ?: M
    }
}

data class ColorPreset(
    val id: String,
    val label: String,
    val fgHex: String,
    val bgHex: String
)

data class QrRenderOptions(
    val payload: String,
    val sizePx: Int = 1024,
    val fgColor: Int = Color.parseColor("#0F172A"),
    val bgColor: Int = Color.WHITE,
    val dotStyle: DotStyle = DotStyle.ROUNDED,
    val eccLevel: EccLevel = EccLevel.M,
    val centerBadgeText: String = "",
    val centerLogoBitmap: Bitmap? = null,
    val bottomCaption: String = ""
)

object QrBitmapRenderer {

    val PRESETS = listOf(
        ColorPreset("classic", "Classic", "#0F172A", "#FFFFFF"),
        ColorPreset("indigo", "Indigo", "#3730A3", "#FFFFFF"),
        ColorPreset("emerald", "Emerald", "#047857", "#FFFFFF"),
        ColorPreset("rose", "Rose", "#BE123C", "#FFFFFF"),
        ColorPreset("violet", "Violet", "#6D28D9", "#FFFFFF"),
        ColorPreset("dark", "Dark", "#F8FAFC", "#0F172A")
    )

    fun render(options: QrRenderOptions): Bitmap {
        val text = options.payload.ifBlank { "https://tools.allpick.org/qr-generator/" }
        val hasCenterDecor = options.centerLogoBitmap != null || options.centerBadgeText.isNotBlank()
        // Auto-promote to High (30%) error correction whenever center logo or text badge is enabled
        val effectiveEcc = if (hasCenterDecor) ErrorCorrectionLevel.H else options.eccLevel.zxing

        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val qrCode = Encoder.encode(text, effectiveEcc, hints)
        val matrix = qrCode.matrix
        val matrixSize = matrix.width

        val qrSize = options.sizePx.coerceIn(320, 2048)
        val caption = options.bottomCaption.trim()
        val captionHeight = if (caption.isNotEmpty()) (qrSize * 0.14f).toInt() else 0
        val totalHeight = qrSize + captionHeight

        val bmp = Bitmap.createBitmap(qrSize, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(options.bgColor)

        val quietModules = 4
        val totalModules = matrixSize + quietModules * 2
        val moduleSize = qrSize.toFloat() / totalModules.toFloat()
        val offset = quietModules * moduleSize

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = options.fgColor
            style = Paint.Style.FILL
        }

        // Draw finder patterns (3 corners) cleanly, then data modules
        drawFinderPattern(canvas, offset, offset, moduleSize, options.fgColor, options.bgColor, options.dotStyle)
        drawFinderPattern(
            canvas,
            offset + (matrixSize - 7) * moduleSize,
            offset,
            moduleSize,
            options.fgColor,
            options.bgColor,
            options.dotStyle
        )
        drawFinderPattern(
            canvas,
            offset,
            offset + (matrixSize - 7) * moduleSize,
            moduleSize,
            options.fgColor,
            options.bgColor,
            options.dotStyle
        )

        val rect = RectF()
        for (y in 0 until matrixSize) {
            for (x in 0 until matrixSize) {
                if (matrix.get(x, y).toInt() != 1) continue
                if (isInFinderZone(x, y, matrixSize)) continue

                val left = offset + x * moduleSize
                val top = offset + y * moduleSize
                when (options.dotStyle) {
                    DotStyle.SQUARE -> {
                        // Tiny +0.4px overlap eliminates hairline subpixel seams on high-DPI screens
                        canvas.drawRect(left, top, left + moduleSize + 0.4f, top + moduleSize + 0.4f, fgPaint)
                    }
                    DotStyle.ROUNDED -> {
                        val inset = moduleSize * 0.08f
                        rect.set(left + inset, top + inset, left + moduleSize - inset, top + moduleSize - inset)
                        val r = moduleSize * 0.30f
                        canvas.drawRoundRect(rect, r, r, fgPaint)
                    }
                    DotStyle.CIRCLE -> {
                        val cx = left + moduleSize * 0.5f
                        val cy = top + moduleSize * 0.5f
                        canvas.drawCircle(cx, cy, moduleSize * 0.43f, fgPaint)
                    }
                }
            }
        }

        // Center Logo or Text Badge (strictly <= 20% width for reliable scanning)
        if (options.centerLogoBitmap != null) {
            drawCenterLogo(canvas, qrSize, options.centerLogoBitmap, options.bgColor, options.fgColor)
        } else if (options.centerBadgeText.isNotBlank()) {
            drawCenterBadge(canvas, qrSize, options.centerBadgeText.trim().take(8), options.fgColor, options.bgColor)
        }

        // Optional Bottom Caption Bar
        if (caption.isNotEmpty()) {
            drawBottomCaption(canvas, qrSize, captionHeight, caption, options.fgColor, options.bgColor)
        }

        return bmp
    }

    private fun isInFinderZone(x: Int, y: Int, size: Int): Boolean {
        val topLeft = x < 7 && y < 7
        val topRight = x >= size - 7 && y < 7
        val bottomLeft = x < 7 && y >= size - 7
        return topLeft || topRight || bottomLeft
    }

    private fun drawFinderPattern(
        canvas: Canvas,
        left: Float,
        top: Float,
        mod: Float,
        fgColor: Int,
        bgColor: Int,
        dotStyle: DotStyle
    ) {
        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor; style = Paint.Style.FILL }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor; style = Paint.Style.FILL }

        val outerR = when (dotStyle) {
            DotStyle.SQUARE -> 0f
            DotStyle.ROUNDED -> mod * 1.35f
            DotStyle.CIRCLE -> mod * 2.1f
        }
        val innerR = when (dotStyle) {
            DotStyle.SQUARE -> 0f
            DotStyle.ROUNDED -> mod * 0.9f
            DotStyle.CIRCLE -> mod * 1.4f
        }
        val coreR = when (dotStyle) {
            DotStyle.SQUARE -> 0f
            DotStyle.ROUNDED -> mod * 0.65f
            DotStyle.CIRCLE -> mod * 1.5f
        }

        canvas.drawRoundRect(RectF(left, top, left + 7 * mod, top + 7 * mod), outerR, outerR, fgPaint)
        canvas.drawRoundRect(RectF(left + mod, top + mod, left + 6 * mod, top + 6 * mod), innerR, innerR, bgPaint)
        canvas.drawRoundRect(RectF(left + 2 * mod, top + 2 * mod, left + 5 * mod, top + 5 * mod), coreR, coreR, fgPaint)
    }

    private fun drawCenterLogo(canvas: Canvas, qrSize: Int, logo: Bitmap, bgColor: Int, fgColor: Int) {
        val boxSize = qrSize * 0.16f
        val pad = qrSize * 0.012f
        val cx = qrSize * 0.5f
        val cy = qrSize * 0.5f

        val bgRect = RectF(cx - boxSize / 2f - pad, cy - boxSize / 2f - pad, cx + boxSize / 2f + pad, cy + boxSize / 2f + pad)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor; style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.STROKE
            strokeWidth = (qrSize * 0.006f).coerceAtLeast(2f)
        }
        val corner = boxSize * 0.22f
        canvas.drawRoundRect(bgRect, corner, corner, bgPaint)
        canvas.drawRoundRect(bgRect, corner, corner, borderPaint)

        // Center-crop square from source logo
        val srcMin = minOf(logo.width, logo.height)
        val srcLeft = (logo.width - srcMin) / 2
        val srcTop = (logo.height - srcMin) / 2
        val srcRect = Rect(srcLeft, srcTop, srcLeft + srcMin, srcTop + srcMin)
        val dstRect = RectF(cx - boxSize / 2f, cy - boxSize / 2f, cx + boxSize / 2f, cy + boxSize / 2f)
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(logo, srcRect, dstRect, imgPaint)
    }

    private fun drawCenterBadge(canvas: Canvas, qrSize: Int, badge: String, fgColor: Int, bgColor: Int) {
        val maxW = qrSize * 0.19f
        val boxH = qrSize * 0.092f
        val cx = qrSize * 0.5f
        val cy = qrSize * 0.5f

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = boxH * 0.54f
        }
        var measuredW = textPaint.measureText(badge)
        while (measuredW > maxW * 0.84f && textPaint.textSize > 12f) {
            textPaint.textSize *= 0.9f
            measuredW = textPaint.measureText(badge)
        }

        val boxW = (measuredW + qrSize * 0.05f).coerceIn(boxH * 1.15f, maxW)
        val haloPad = qrSize * 0.014f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor; style = Paint.Style.FILL }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgColor; style = Paint.Style.FILL }

        val haloRect = RectF(cx - boxW / 2f - haloPad, cy - boxH / 2f - haloPad, cx + boxW / 2f + haloPad, cy + boxH / 2f + haloPad)
        val pillRect = RectF(cx - boxW / 2f, cy - boxH / 2f, cx + boxW / 2f, cy + boxH / 2f)

        canvas.drawRoundRect(haloRect, boxH * 0.36f, boxH * 0.36f, haloPaint)
        canvas.drawRoundRect(pillRect, boxH * 0.28f, boxH * 0.28f, pillPaint)

        val fm = textPaint.fontMetrics
        val baselineY = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(badge, cx, baselineY, textPaint)
    }

    private fun drawBottomCaption(
        canvas: Canvas,
        qrSize: Int,
        captionHeight: Int,
        caption: String,
        fgColor: Int,
        bgColor: Int
    ) {
        val marginX = qrSize * 0.06f
        val pillTop = qrSize.toFloat()
        val pillBottom = qrSize + captionHeight - qrSize * 0.035f
        val pillRect = RectF(marginX, pillTop, qrSize - marginX, pillBottom)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fgColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(pillRect, captionHeight * 0.24f, captionHeight * 0.24f, pillPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            textSize = captionHeight * 0.38f
        }
        val maxTextW = pillRect.width() * 0.90f
        while (textPaint.measureText(caption) > maxTextW && textPaint.textSize > 14f) {
            textPaint.textSize *= 0.92f
        }
        val fm = textPaint.fontMetrics
        val cy = (pillRect.top + pillRect.bottom) * 0.5f
        val baselineY = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(caption, qrSize * 0.5f, baselineY, textPaint)
    }
}
