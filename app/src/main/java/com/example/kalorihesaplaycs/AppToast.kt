package com.example.kalorihesaplaycs

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.color.MaterialColors

enum class ToastType {
    INFO, SUCCESS, ERROR
}

private const val TOAST_TAG = "app_custom_toast_view"

fun Activity.showAppToast(
    message: String,
    type: ToastType = ToastType.INFO,
    durationMs: Long = 2600L
) {
    if (isFinishing || isDestroyed) return
    val root = findViewById<ViewGroup>(android.R.id.content) ?: return
    showToastInContainer(root, message, type, durationMs)
}

fun Dialog.showAppToast(
    message: String,
    type: ToastType = ToastType.INFO,
    durationMs: Long = 2600L
) {
    if (!isShowing) return
    val root = window?.decorView as? ViewGroup ?: return
    showToastInContainer(root, message, type, durationMs)
}

private fun showToastInContainer(
    container: ViewGroup,
    message: String,
    type: ToastType,
    durationMs: Long
) {
    container.findViewWithTag<View>(TOAST_TAG)?.let { oldView ->
        oldView.animate().cancel()
        container.removeView(oldView)
    }

    val context = container.context
    val density = context.resources.displayMetrics.density
    val toastView = LayoutInflater.from(context).inflate(R.layout.view_app_toast, container, false)
    toastView.tag = TOAST_TAG

    val dotView = toastView.findViewById<View>(R.id.viewToastDot)
    val textView = toastView.findViewById<TextView>(R.id.tvToastMessage)
    textView.text = message

    val dotColor = when (type) {
        ToastType.SUCCESS -> Color.parseColor("#22C55E")
        ToastType.ERROR -> Color.parseColor("#EF4444")
        ToastType.INFO -> MaterialColors.getColor(
            toastView,
            androidx.appcompat.R.attr.colorPrimary,
            Color.GRAY
        )
    }
    dotView.backgroundTintList = ColorStateList.valueOf(dotColor)

    val statusBarHeight = ViewCompat.getRootWindowInsets(container)
        ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top
        ?: (32 * density).toInt()

    val params = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT,
        FrameLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        topMargin = statusBarHeight + (12 * density).toInt()
        marginStart = (16 * density).toInt()
        marginEnd = (16 * density).toInt()
    }

    toastView.alpha = 0f
    toastView.translationY = -28f * density
    toastView.elevation = 24f * density

    container.addView(toastView, params)

    toastView.animate()
        .alpha(1f)
        .translationY(0f)
        .setDuration(220L)
        .start()

    toastView.postDelayed({
        if (toastView.parent == container) {
            toastView.animate()
                .alpha(0f)
                .translationY(-24f * density)
                .setDuration(200L)
                .withEndAction {
                    if (toastView.parent == container) {
                        container.removeView(toastView)
                    }
                }
                .start()
        }
    }, durationMs)
}