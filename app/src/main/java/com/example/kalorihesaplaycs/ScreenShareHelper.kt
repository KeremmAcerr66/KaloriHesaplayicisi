package com.example.kalorihesaplaycs

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager

fun Activity.allowScreenSharing(rootView: View) {
    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        setSensitivityRecursively(rootView, View.CONTENT_SENSITIVITY_NOT_SENSITIVE)
    }
}

fun Activity.blockScreenCapture(rootView: View) {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        setSensitivityRecursively(rootView, View.CONTENT_SENSITIVITY_SENSITIVE)
    }
}

private fun setSensitivityRecursively(view: View, sensitivity: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        view.contentSensitivity = sensitivity
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                setSensitivityRecursively(view.getChildAt(i), sensitivity)
            }
        }
    }
}
