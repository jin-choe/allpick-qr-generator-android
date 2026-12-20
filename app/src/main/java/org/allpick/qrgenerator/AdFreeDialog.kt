package org.allpick.qrgenerator

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Clean MaterialAlertDialog offering Monthly and Yearly Ad-Free subscription plans,
 * active subscription status badge, and Restore Purchases action.
 */
object AdFreeDialog {

    fun show(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return

        AdFreeBillingManager.initialize(activity)
        val isAdFree = AdFreeBillingManager.isAdFree(activity)
        val dp = activity.resources.displayMetrics.density

        val indigo = ContextCompat.getColor(activity, R.color.primary_indigo)
        val emerald = ContextCompat.getColor(activity, R.color.accent_emerald)
        val textPrimary = ContextCompat.getColor(activity, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(activity, R.color.text_secondary)
        val borderSubtle = ContextCompat.getColor(activity, R.color.border_subtle)

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (10 * dp).toInt(), (20 * dp).toInt(), (6 * dp).toInt())
        }

        val tvSubtitle = TextView(activity).apply {
            text = activity.getString(R.string.ad_free_dialog_subtitle)
            setTextColor(textSecondary)
            textSize = 13f
            setLineSpacing(2f * dp, 1f)
        }
        container.addView(tvSubtitle)

        if (isAdFree) {
            val activeBadge = TextView(activity).apply {
                text = activity.getString(R.string.ad_free_active_badge)
                setTextColor(emerald)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#ECFDF5"))
                    cornerRadius = 10f * dp
                    setStroke((1 * dp).toInt(), emerald)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (12 * dp).toInt()
                }
            }
            container.addView(activeBadge)
        }

        val monthlyPrice = AdFreeBillingManager.getFormattedPrice(
            activity,
            AdFreeBillingManager.BASE_PLAN_MONTHLY
        )
        val yearlyPrice = AdFreeBillingManager.getFormattedPrice(
            activity,
            AdFreeBillingManager.BASE_PLAN_YEARLY
        )

        val monthlyCard = buildPlanCard(
            activity = activity,
            dp = dp,
            title = activity.getString(R.string.ad_free_plan_monthly_title),
            subtitle = activity.getString(R.string.ad_free_plan_monthly_desc),
            price = monthlyPrice,
            badgeText = null,
            highlighted = false,
            accentColor = indigo,
            borderColor = borderSubtle,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            dimmed = isAdFree
        ) {
            AdFreeBillingManager.launchSubscription(
                activity,
                AdFreeBillingManager.BASE_PLAN_MONTHLY
            ) { msg ->
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
            }
        }
        container.addView(monthlyCard)

        val yearlyCard = buildPlanCard(
            activity = activity,
            dp = dp,
            title = activity.getString(R.string.ad_free_plan_yearly_title),
            subtitle = activity.getString(R.string.ad_free_plan_yearly_desc),
            price = yearlyPrice,
            badgeText = activity.getString(R.string.ad_free_plan_yearly_badge),
            highlighted = true,
            accentColor = indigo,
            borderColor = indigo,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            dimmed = isAdFree
        ) {
            AdFreeBillingManager.launchSubscription(
                activity,
                AdFreeBillingManager.BASE_PLAN_YEARLY
            ) { msg ->
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
            }
        }
        container.addView(yearlyCard)

        val scrollView = ScrollView(activity).apply {
            addView(container)
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.ad_free_dialog_title)
            .setView(scrollView)
            .setNeutralButton(R.string.ad_free_restore) { _, _ ->
                AdFreeBillingManager.refreshPurchases(activity) { active ->
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        val msgRes = if (active) {
                            R.string.ad_free_restore_success
                        } else {
                            R.string.ad_free_restore_none
                        }
                        Toast.makeText(activity, activity.getString(msgRes), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.action_close, null)
            .create()

        val purchaseListener: (Boolean) -> Unit = { nowAdFree ->
            if (nowAdFree && !isAdFree && dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                dialog.dismiss()
            }
        }
        AdFreeBillingManager.addListener(purchaseListener)
        dialog.setOnDismissListener {
            AdFreeBillingManager.removeListener(purchaseListener)
        }
        dialog.show()
    }

    private fun buildPlanCard(
        activity: Activity,
        dp: Float,
        title: String,
        subtitle: String,
        price: String,
        badgeText: String?,
        highlighted: Boolean,
        accentColor: Int,
        borderColor: Int,
        textPrimary: Int,
        textSecondary: Int,
        dimmed: Boolean,
        onClick: () -> Unit
    ): View {
        val card = MaterialCardView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (10 * dp).toInt()
            }
            radius = 12f * dp
            cardElevation = 0f
            setCardBackgroundColor(
                if (highlighted) Color.parseColor("#EEF2FF") else Color.WHITE
            )
            strokeColor = borderColor
            strokeWidth = (if (highlighted) 2 * dp else 1 * dp).toInt()
            alpha = if (dimmed) 0.55f else 1f
            isEnabled = !dimmed
            isClickable = !dimmed
            isFocusable = !dimmed
            if (!dimmed) {
                setOnClickListener { onClick() }
            }
        }

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
        }

        val leftCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = (10 * dp).toInt()
            }
        }

        val titleRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val tvTitle = TextView(activity).apply {
            text = title
            setTextColor(textPrimary)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }
        titleRow.addView(tvTitle)

        if (!badgeText.isNullOrBlank()) {
            val tvBadge = TextView(activity).apply {
                text = badgeText
                setTextColor(Color.WHITE)
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setPadding((7 * dp).toInt(), (2 * dp).toInt(), (7 * dp).toInt(), (2 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(accentColor)
                    cornerRadius = 6f * dp
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (8 * dp).toInt()
                }
            }
            titleRow.addView(tvBadge)
        }

        val tvDesc = TextView(activity).apply {
            text = subtitle
            setTextColor(textSecondary)
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (2 * dp).toInt()
            }
        }

        leftCol.addView(titleRow)
        leftCol.addView(tvDesc)

        val tvPrice = TextView(activity).apply {
            text = price
            setTextColor(if (highlighted) accentColor else textPrimary)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.END
        }

        row.addView(leftCol)
        row.addView(tvPrice)
        card.addView(row)
        return card
    }
}
