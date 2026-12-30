package org.allpick.qrgenerator

import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.Window
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

object SystemBarsHelper {

    private data class InitialPadding(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    fun applyEdgeToEdge(
        activity: AppCompatActivity,
        topBar: View,
        contentView: View? = null,
        bottomBar: View? = null,
        lightStatusBars: Boolean = false,
        lightNavigationBars: Boolean = true
    ) {
        configureWindow(
            window = activity.window,
            lightStatusBars = lightStatusBars,
            lightNavigationBars = lightNavigationBars
        )

        applyInsetsPadding(
            view = topBar,
            applyLeft = true,
            applyTop = true,
            applyRight = true,
            applyBottom = false
        )

        if (contentView != null) {
            val initial = InitialPadding(
                left = contentView.paddingLeft,
                top = contentView.paddingTop,
                right = contentView.paddingRight,
                bottom = contentView.paddingBottom
            )
            ViewCompat.setOnApplyWindowInsetsListener(contentView) { v, windowInsets ->
                val bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
                val bottomBarVisible = bottomBar != null && bottomBar.visibility != View.GONE
                val extraBottom = if (!bottomBarVisible) {
                    maxOf(bars.bottom, ime.bottom)
                } else {
                    maxOf(0, ime.bottom - bars.bottom)
                }
                v.setPadding(
                    initial.left + bars.left,
                    initial.top,
                    initial.right + bars.right,
                    initial.bottom + extraBottom
                )
                windowInsets
            }
            requestApplyInsetsWhenAttached(contentView)
        }

        if (bottomBar != null) {
            applyInsetsPadding(
                view = bottomBar,
                applyLeft = true,
                applyTop = false,
                applyRight = true,
                applyBottom = true
            )
        }
    }

    fun configureWindow(
        window: Window,
        lightStatusBars: Boolean = false,
        lightNavigationBars: Boolean = true
    ) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = lightStatusBars
        controller.isAppearanceLightNavigationBars = lightNavigationBars
    }

    fun applyInsetsPadding(
        view: View,
        applyLeft: Boolean = false,
        applyTop: Boolean = false,
        applyRight: Boolean = false,
        applyBottom: Boolean = false
    ) {
        val initial = InitialPadding(
            left = view.paddingLeft,
            top = view.paddingTop,
            right = view.paddingRight,
            bottom = view.paddingBottom
        )
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(
                initial.left + if (applyLeft) bars.left else 0,
                initial.top + if (applyTop) bars.top else 0,
                initial.right + if (applyRight) bars.right else 0,
                initial.bottom + if (applyBottom) bars.bottom else 0
            )
            windowInsets
        }
        requestApplyInsetsWhenAttached(view)
    }

    private fun requestApplyInsetsWhenAttached(view: View) {
        if (view.isAttachedToWindow) {
            ViewCompat.requestApplyInsets(view)
        } else {
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    ViewCompat.requestApplyInsets(v)
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            })
        }
    }
}
