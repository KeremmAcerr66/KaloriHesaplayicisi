package com.example.kalorihesaplaycs

import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.max

fun ComponentActivity.setupEdgeToEdge(rootView: View, includeIme: Boolean = false) {
    val isDark = ThemeHelper.isDarkMode(this)
    val barStyle = if (isDark) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    }
    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
    rootView.applySystemBarInsets(includeIme = includeIme)
}

fun View.applySystemBarInsets(includeIme: Boolean = false) {
    val initialLeft = paddingLeft
    val initialTop = paddingTop
    val initialRight = paddingRight
    val initialBottom = paddingBottom

    ViewCompat.setOnApplyWindowInsetsListener(this) { view, windowInsets ->
        val sysBars = windowInsets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val imeBottom = if (includeIme) {
            windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        } else {
            0
        }

        view.setPadding(
            initialLeft + sysBars.left,
            initialTop + sysBars.top,
            initialRight + sysBars.right,
            initialBottom + max(sysBars.bottom, imeBottom)
        )
        windowInsets
    }
    ViewCompat.requestApplyInsets(this)
}
