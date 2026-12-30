package org.allpick.qrgenerator

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Clean MaterialAlertDialog offering Monthly and Yearly Ad-Free subscription plans,
 * active subscription status badge, Manage Subscription link, and Restore Purchases action.
 */
object AdFreeDialog {

    internal const val TAG_MANAGE_SUBSCRIPTION = "btn_manage_subscription"
    internal const val TAG_MONTHLY_CARD = "card_monthly_plan"
    internal const val TAG_YEARLY_CARD = "card_yearly_plan"

    private data class PlanCardViews(
        val card: MaterialCardView,
        val priceView: TextView
    )

    fun show(activity: Activity) {
        showDialog(activity)
    }

    internal fun showDialog(activity: Activity): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null

        AdFreeBillingManager.initialize(activity)
        val initialAdFree = AdFreeBillingManager.isAdFree(activity)
        val dp = activity.resources.displayMetrics.density
        var purchaseInFlight = false
        var restoreInFlight = false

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

        if (initialAdFree) {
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

            val manageBtn = MaterialButton(activity).apply {
                tag = TAG_MANAGE_SUBSCRIPTION
                text = activity.getString(R.string.btn_manage_subscription)
                isAllCaps = false
                textSize = 13f
                setTextColor(emerald)
                backgroundTintList = ColorStateList.valueOf(Color.WHITE)
                strokeColor = ColorStateList.valueOf(emerald)
                strokeWidth = (1 * dp).toInt()
                cornerRadius = (10 * dp).toInt()
                insetTop = 0
                insetBottom = 0
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * dp).toInt()
                }
                setOnClickListener { openManageSubscription(activity) }
            }
            container.addView(manageBtn)
        }

        lateinit var monthlyViews: PlanCardViews
        lateinit var yearlyViews: PlanCardViews

        fun syncCardStates() {
            val disabled = AdFreeBillingManager.isAdFree(activity) || purchaseInFlight || restoreInFlight
            val alphaVal = if (disabled) 0.55f else 1f
            monthlyViews.card.alpha = alphaVal
            monthlyViews.card.isEnabled = !disabled
            monthlyViews.card.isClickable = !disabled
            monthlyViews.card.isFocusable = !disabled
            yearlyViews.card.alpha = alphaVal
            yearlyViews.card.isEnabled = !disabled
            yearlyViews.card.isClickable = !disabled
            yearlyViews.card.isFocusable = !disabled
        }

        fun launchPlan(basePlanId: String) {
            if (purchaseInFlight || restoreInFlight || AdFreeBillingManager.isAdFree(activity)) return
            purchaseInFlight = true
            syncCardStates()
            AdFreeBillingManager.launchSubscription(
                activity = activity,
                basePlanId = basePlanId,
                onMessage = { msg ->
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                onFlowEnded = {
                    purchaseInFlight = false
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        syncCardStates()
                    }
                }
            )
        }

        val monthlyPrice = AdFreeBillingManager.getFormattedPrice(
            activity,
            AdFreeBillingManager.BASE_PLAN_MONTHLY
        )
        val yearlyPrice = AdFreeBillingManager.getFormattedPrice(
            activity,
            AdFreeBillingManager.BASE_PLAN_YEARLY
        )

        monthlyViews = buildPlanCard(
            activity = activity,
            dp = dp,
            cardTag = TAG_MONTHLY_CARD,
            title = activity.getString(R.string.ad_free_plan_monthly_title),
            subtitle = activity.getString(R.string.ad_free_plan_monthly_desc),
            price = monthlyPrice,
            badgeText = null,
            highlighted = false,
            accentColor = indigo,
            borderColor = borderSubtle,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            dimmed = initialAdFree
        ) {
            launchPlan(AdFreeBillingManager.BASE_PLAN_MONTHLY)
        }
        container.addView(monthlyViews.card)

        yearlyViews = buildPlanCard(
            activity = activity,
            dp = dp,
            cardTag = TAG_YEARLY_CARD,
            title = activity.getString(R.string.ad_free_plan_yearly_title),
            subtitle = activity.getString(R.string.ad_free_plan_yearly_desc),
            price = yearlyPrice,
            badgeText = activity.getString(R.string.ad_free_plan_yearly_badge),
            highlighted = true,
            accentColor = indigo,
            borderColor = indigo,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            dimmed = initialAdFree
        ) {
            launchPlan(AdFreeBillingManager.BASE_PLAN_YEARLY)
        }
        container.addView(yearlyViews.card)

        val scrollView = ScrollView(activity).apply {
            addView(container)
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.ad_free_dialog_title)
            .setView(scrollView)
            .setNeutralButton(R.string.ad_free_restore, null)
            .setNegativeButton(R.string.action_close, null)
            .create()

        val purchaseListener: (Boolean) -> Unit = { nowAdFree ->
            if (nowAdFree && !initialAdFree && dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                dialog.dismiss()
            } else if (dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                syncCardStates()
            }
        }
        val priceListener: () -> Unit = {
            if (dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                monthlyViews.priceView.text = AdFreeBillingManager.getFormattedPrice(
                    activity,
                    AdFreeBillingManager.BASE_PLAN_MONTHLY
                )
                yearlyViews.priceView.text = AdFreeBillingManager.getFormattedPrice(
                    activity,
                    AdFreeBillingManager.BASE_PLAN_YEARLY
                )
            }
        }

        AdFreeBillingManager.addListener(purchaseListener)
        AdFreeBillingManager.addPriceListener(priceListener)
        dialog.setOnDismissListener {
            AdFreeBillingManager.removeListener(purchaseListener)
            AdFreeBillingManager.removePriceListener(priceListener)
        }
        dialog.show()

        // Override Restore button AFTER show() so dialog stays open during query
        val restoreBtn = dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
        restoreBtn?.setOnClickListener {
            if (restoreInFlight || purchaseInFlight) return@setOnClickListener
            restoreInFlight = true
            restoreBtn.isEnabled = false
            syncCardStates()
            AdFreeBillingManager.refreshPurchases(activity) { active ->
                restoreInFlight = false
                if (activity.isFinishing || activity.isDestroyed) return@refreshPurchases
                restoreBtn.isEnabled = true
                syncCardStates()
                val msgRes = if (active) {
                    R.string.ad_free_restore_success
                } else {
                    R.string.ad_free_restore_none
                }
                Toast.makeText(activity, activity.getString(msgRes), Toast.LENGTH_SHORT).show()
                if (active && dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }

        return dialog
    }

    private fun openManageSubscription(activity: Activity) {
        val uri = Uri.parse(
            "https://play.google.com/store/account/subscriptions?sku=${AdFreeBillingManager.PRODUCT_ID_AD_FREE}&package=${activity.packageName}"
        )
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Throwable) {
            // No browser / Play Store available
        }
    }

    private fun buildPlanCard(
        activity: Activity,
        dp: Float,
        cardTag: String,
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
    ): PlanCardViews {
        val card = MaterialCardView(activity).apply {
            tag = cardTag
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
            setOnClickListener {
                if (isEnabled) onClick()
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
        return PlanCardViews(card = card, priceView = tvPrice)
    }
}
