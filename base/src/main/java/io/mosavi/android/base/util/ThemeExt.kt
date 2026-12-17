package io.mosavi.android.base.util

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.util.TypedValue
import androidx.annotation.AttrRes
import androidx.appcompat.app.AppCompatDelegate
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.UIMode

fun Context.resolveThemedColor(@AttrRes resId: Int): Int {
    return TypedValue().apply {
        theme.resolveAttribute(resId, this, true)
    }.data
}

fun Context.resolveThemedBoolean(@AttrRes resId: Int): Boolean {
    return TypedValue().apply {
        theme.resolveAttribute(resId, this, true)
    }.data != 0
}

fun Context.resolveThemedResourceId(@AttrRes resId: Int): Int {
    return TypedValue().apply {
        theme.resolveAttribute(resId, this, true)
    }.resourceId
}

fun Context.setAppTheme(uiMode: String) {
    val uiModeManager = getSystemService(Application.UI_MODE_SERVICE) as UiModeManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        uiModeManager.setApplicationNightMode(
            when (uiMode) {
                UIMode.Auto.name -> UiModeManager.MODE_NIGHT_AUTO
                UIMode.Day.name -> UiModeManager.MODE_NIGHT_NO
                UIMode.Night.name -> UiModeManager.MODE_NIGHT_YES
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
        )
    } else {
        AppCompatDelegate.setDefaultNightMode(
            when (uiMode) {
                UIMode.Auto.name -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                UIMode.Day.name -> AppCompatDelegate.MODE_NIGHT_NO
                UIMode.Night.name -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }
}

fun Context.isLightTheme(): Boolean {
    val uiMode = UserManager.getCurrentUserProfile()?.uiMode
    when (uiMode) {
        UIMode.Auto.name -> {
            val currentNightMode =
                Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            return when (currentNightMode) {
                Configuration.UI_MODE_NIGHT_NO -> {
                    true
                }

                Configuration.UI_MODE_NIGHT_YES -> {
                    false
                }

                else -> {
                    true
                }
            }
        }

        UIMode.Day.name -> return true
        UIMode.Night.name -> return false
        else -> return true
    }
}
