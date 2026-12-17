package io.mosavi.android.toolkit.camera.extensions

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.camera.core.AspectRatio
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams

/**
 * Dynamically sets the aspect ratio (dimensionRatio) and position of a ConstraintLayout child View from an AspectRatio constant
 *
 * @param aspectRatio see androidx.camera.core.AspectRatio; supports RATIO_4_3 and RATIO_16_9
 * @param isLandscape whether in landscape mode; true centers it, false shows it at the top
 */
fun View.updateConstraintDimensionRatio(aspectRatio: Int, isLandscape: Boolean = false) {
    val ratioStr = when {
        isLandscape -> {
            when (aspectRatio) {
                AspectRatio.RATIO_4_3 -> "H,4:3"
                AspectRatio.RATIO_16_9 -> "H,16:9"
                else -> "H,16:9"
            }
        }
        else -> {
            when (aspectRatio) {
                AspectRatio.RATIO_4_3 -> "H,3:4"
                AspectRatio.RATIO_16_9 -> "H,9:16"
                else -> "H,9:16"
            }
        }
    }

    val params = layoutParams
    if (params is ConstraintLayout.LayoutParams) {
        params.dimensionRatio = ratioStr

        if (isLandscape) {
            // Landscape: centered
            params.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            params.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            params.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            params.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
        } else {
            // Portrait: at the top
            params.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            params.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            params.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            params.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
        }

        layoutParams = params

        post {
            val position = if (isLandscape) "CENTER" else "TOP"
            Log.v("CaptureLog", "updateConstraintDimensionRatio() " +
                    "ratio: $ratioStr, position: $position, isLandscape: $isLandscape, " +
                    "width: $width, height: $height")
        }
    } else {
        throw IllegalStateException("View's LayoutParams is not ConstraintLayout.LayoutParams")
    }
}

fun View.applyTopMarginFromSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val fallbackTop = getStatusBarHeight(context)
        val topInset = if (systemBars.top > 0) systemBars.top else fallbackTop
        view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = topInset
        }
        insets
    }
}

fun View.applyBottomMarginFromSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val fallbackBottom = getNavigationBarHeight(context)
        val bottomInset = if (systemBars.bottom > 0) systemBars.bottom else fallbackBottom
        view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = bottomInset
        }
        insets
    }
}

@SuppressLint("InternalInsetResource")
fun getNavigationBarHeight(context: Context): Int {
    val resourceId = context.resources.getIdentifier("navigation_bar_height", "dimen", "android")
    return if (resourceId > 0) {
        context.resources.getDimensionPixelSize(resourceId)
    } else 0
}

@SuppressLint("InternalInsetResource")
fun getStatusBarHeight(context: Context): Int {
    val resourceId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
    return if (resourceId > 0) {
        context.resources.getDimensionPixelSize(resourceId)
    } else {
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            30f,
            context.resources.displayMetrics
        ).toInt()
    }
}

