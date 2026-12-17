/*
 * Copyright (C) 2018 Drake, Inc. https://github.com/liangjingkanji
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.mosavi.android.toolkit.keyboard

import android.app.Activity
import android.app.Dialog
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.mosavi.android.sdk.util.L
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.min


object SoftInput {
    /** Hides the keyboard on [Lifecycle.Event.ON_DESTROY] */
    internal val hideSoftInputObserver = LifecycleEventObserver { source, event ->
        if (event == Lifecycle.Event.ON_DESTROY) {
            if (source is Activity) {
                source.hideSoftInput()
            } else if (source is Fragment) {
                source.hideSoftInput()
            }
        }
    }

    /** Forces compatibility mode, i.e. disables keyboard animation */
    var isSoftInputCompatMode = false

    var isNotSupportWindowInsets = true
}

/**
 * Keeps the given view [float] floating above the soft keyboard when it shows
 * Repeated calls override each other, e.g. a Fragment's call overrides its Activity's call
 *
 * On API 21+ this method uses [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]
 * Has no effect below API 21
 *
 * @param float the view to float above the soft keyboard
 * @param transition the view to move when the soft keyboard shows / hides, moved via [View.setTranslationY]
 * @param editText the keyboard listener only fires when this view has focus; null means any view triggers it
 * @param margin spacing between the floating view and the soft keyboard
 * @param setPadding move the [transition] view via [View.setPadding] so scrollable views shrink automatically, instead of shifting up via [View.setTranslationY]
 * @param onChanged listens for whether the soft keyboard is shown
 *
 * @see getSoftInputHeight soft keyboard height
 */
@JvmOverloads
fun Activity.setWindowSoftInput(
    float: View? = null,
    transition: View? = float?.parent as? View,
    editText: View? = null,
    margin: Int = 0,
    setPadding: Boolean = false,
    onChanged: ((translationY: Float) -> Unit)? = null,
) {
    if (this is ComponentActivity) {
        lifecycle.addObserver(SoftInput.hideSoftInputObserver)
    }
    window.setWindowSoftInput(float, transition, editText, margin, setPadding, onChanged)
}

/**
 * If the Fragment isn't created immediately, configure [[WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]] for the Fragment's Activity
 *
 * Keeps the given view [float] floating above the soft keyboard when it shows
 * Repeated calls override each other, e.g. a Fragment's call overrides its Activity's call
 *
 * On API 21+ this method uses [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]
 * Has no effect below API 21
 *
 * @param float the view to float above the soft keyboard
 * @param transition the view to move when the soft keyboard shows / hides, moved via [View.setTranslationY]
 * @param editText the keyboard listener only fires when this view has focus; null means any view triggers it
 * @param margin spacing between the floating view and the soft keyboard
 * @param setPadding move the [transition] view via [View.setPadding] so scrollable views shrink automatically, instead of shifting up via [View.setTranslationY]
 * @param onChanged listens for whether the soft keyboard is shown
 *
 * @see getSoftInputHeight soft keyboard height
 */
@JvmOverloads
fun Fragment.setWindowSoftInput(
    float: View? = null,
    transition: View? = view,
    editText: View? = null,
    margin: Int = 0,
    setPadding: Boolean = false,
    onChanged: ((translationY: Float) -> Unit)? = null,
) {
    lifecycle.addObserver(SoftInput.hideSoftInputObserver)
    requireActivity().window.setWindowSoftInput(
        float,
        transition,
        editText,
        margin,
        setPadding,
        onChanged
    )
}

/**
 * Keeps the given view [float] floating above the soft keyboard when it shows
 * Repeated calls override each other, e.g. a Fragment's call overrides its Activity's call
 *
 * On API 21+ this method uses [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]
 * Has no effect below API 21
 *
 * @param float the view to float above the soft keyboard
 * @param transition the view to move when the soft keyboard shows / hides, moved via [View.setTranslationY]
 * @param editText the keyboard listener only fires when this view has focus; null means any view triggers it
 * @param margin spacing between the floating view and the soft keyboard
 * @param setPadding move the [transition] view via [View.setPadding] so scrollable views shrink automatically, instead of shifting up via [View.setTranslationY]
 * @param onChanged listens for whether the soft keyboard is shown
 *
 * @see getSoftInputHeight soft keyboard height
 */
@JvmOverloads
fun DialogFragment.setWindowSoftInput(
    float: View? = null,
    transition: View? = view,
    editText: View? = null,
    margin: Int = 0,
    setPadding: Boolean = false,
    onChanged: ((translationY: Float) -> Unit)? = null,
) {
    lifecycle.addObserver(SoftInput.hideSoftInputObserver)
    dialog?.window?.setWindowSoftInput(float, transition, editText, margin, setPadding, onChanged)
}

/**
 * Keeps the given view [float] floating above the soft keyboard when it shows
 * Repeated calls override each other, e.g. a Fragment's call overrides its Activity's call
 *
 * On API 21+ this method uses [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]
 * Has no effect below API 21
 *
 * @param float the view to float above the soft keyboard
 * @param transition the view to move when the soft keyboard shows / hides, moved via [View.setTranslationY]
 * @param editText the keyboard listener only fires when this view has focus; null means any view triggers it
 * @param margin spacing between the floating view and the soft keyboard
 * @param setPadding move the [transition] view via [View.setPadding] so scrollable views shrink automatically, instead of shifting up via [View.setTranslationY]
 * @param onChanged listens for whether the soft keyboard is shown
 *
 * @see getSoftInputHeight soft keyboard height
 */
@JvmOverloads
fun BottomSheetDialogFragment.setWindowSoftInput(
    float: View? = null,
    transition: View? = dialog?.findViewById(com.google.android.material.R.id.design_bottom_sheet),
    editText: View? = null,
    margin: Int = 0,
    setPadding: Boolean = false,
    onChanged: ((translationY: Float) -> Unit)? = null,
) {
    lifecycle.addObserver(SoftInput.hideSoftInputObserver)
    dialog?.window?.setWindowSoftInput(float, transition, editText, margin, setPadding, onChanged)
}

/**
 * Keeps the given view [float] floating above the soft keyboard when it shows
 * Repeated calls override each other, e.g. a Fragment's call overrides its Activity's call
 *
 * On API 21+ this method uses [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]
 * Has no effect below API 21
 *
 * @param float the view to float above the soft keyboard
 * @param transition the view to move when the soft keyboard shows / hides, moved via [View.setTranslationY]
 * @param editText the keyboard listener only fires when this view has focus; null means any view triggers it
 * @param margin spacing between the floating view and the soft keyboard
 * @param setPadding move the [transition] view via [View.setPadding] so scrollable views shrink automatically, instead of shifting up via [View.setTranslationY]
 * @param onChanged listens for whether the soft keyboard is shown
 *
 * @see getSoftInputHeight soft keyboard height
 */
@JvmOverloads
fun Dialog.setWindowSoftInput(
    float: View? = null,
    transition: View? = window?.decorView,
    editText: View? = null,
    margin: Int = 0,
    setPadding: Boolean = false,
    onChanged: ((translationY: Float) -> Unit)? = null,
) = window?.setWindowSoftInput(float, transition, editText, margin, setPadding, onChanged)

/**
 * Keeps the given view [float] floating above the soft keyboard when it shows
 * Repeated calls override each other, e.g. a Fragment's call overrides its Activity's call
 *
 * On API 21+ this method uses [WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING]
 * Has no effect below API 21
 *
 * @param float the view to float above the soft keyboard
 * @param transition the view to move when the soft keyboard shows / hides, moved via [View.setTranslationY]
 * @param editText the keyboard listener only fires when this view has focus; null means any view triggers it
 * @param margin spacing between the floating view and the soft keyboard
 * @param setPadding move the [transition] view via [View.setPadding] so scrollable views shrink automatically, instead of shifting up via [View.setTranslationY]
 * @param onChanged listens for whether the soft keyboard is shown
 *
 * @see getSoftInputHeight soft keyboard height
 */
@JvmOverloads
fun Window.setWindowSoftInput(
    float: View? = null,
    transition: View? = null,
    editText: View? = null,
    margin: Int = 0,
    setPadding: Boolean = false,
    onChanged: ((translationY: Float) -> Unit)? = null,
) {
    // Below API 21 the experience doesn't matter, so it's not supported
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return
    // Some systems don't support WindowInsets, so use a compatibility fallback
    SoftInput.isNotSupportWindowInsets = isNotSupportWindowInsets()
    if (SoftInput.isNotSupportWindowInsets) {
        L.d("not support window insets animation")
        return setWindowSoftInputCompatible(float, transition, editText, margin, onChanged)
    }
    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
    var matchEditText = false
    var hasSoftInput = false
    var floatInitialBottom = 0
    var startAnimation: WindowInsetsAnimationCompat? = null
    var transitionY = 0f
    val callback =
        object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {

            override fun onStart(
                animation: WindowInsetsAnimationCompat,
                bounds: WindowInsetsAnimationCompat.BoundsCompat,
            ): WindowInsetsAnimationCompat.BoundsCompat {
                if (float == null || transition == null) return bounds
                hasSoftInput = ViewCompat.getRootWindowInsets(decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) ?: false
                startAnimation = animation
                if (hasSoftInput) matchEditText = editText == null || editText.hasFocus()
                if (hasSoftInput) {
                    floatInitialBottom = run {
                        val r = IntArray(2)
                        float.getLocationInWindow(r)
                        r[1] + float.height
                    }
                }
                return bounds
            }

            override fun onEnd(animation: WindowInsetsAnimationCompat) {
                super.onEnd(animation)
                if (!hasSoftInput) {
                    if (setPadding) {
                        if (transition?.bottom != 0)
                            transition?.setPadding(0, 0, 0, 0)
                    }
                } else {
                    transition?.let {
                        it.postDelayed({
                            try {
                                val imeHeight = ViewCompat.getRootWindowInsets(decorView)
                                    ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                                val height =
                                    ((decorView.bottom - imeHeight) - floatInitialBottom - margin).absoluteValue
                                if (it.paddingBottom < height) {
                                    it.setPadding(0, 0, 0, height)
                                }
                            } catch (e: Exception) {
                                L.e(e)
                            }
                        }, 100)
                    }
                }
                if (matchEditText) onChanged?.invoke(transitionY)
            }

            override fun onProgress(
                insets: WindowInsetsCompat,
                runningAnimations: MutableList<WindowInsetsAnimationCompat>,
            ): WindowInsetsCompat {
                val fraction = startAnimation?.fraction
                if (fraction == null || float == null || transition == null || !matchEditText) return insets
                val softInputHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                val softInputTop = decorView.bottom - softInputHeight
                if (hasSoftInput && softInputTop < floatInitialBottom) {
                    val offset = (softInputTop - floatInitialBottom - margin).toFloat()
                    if (setPadding) {
                        transition.setPadding(0, 0, 0, -offset.toInt())
                        transitionY = -offset
                    } else {
                        transition.translationY = offset
                        transitionY = offset
                    }
                } else if (!hasSoftInput) {
                    if (setPadding) {
                        transition.setPadding(
                            0,
                            0,
                            0,
                            max((transitionY - transitionY * (fraction + 0.5f)), 0f).toInt()
                        )
                    } else {
                        transition.translationY =
                            min(transitionY - transitionY * (fraction + 0.5f), 0f)
                    }
                }
                return insets
            }
        }
    ViewCompat.setWindowInsetsAnimationCallback(decorView, callback)
}

fun Window.isNotSupportWindowInsets() =
    !decorView.isSystemInsetsAnimationSupport() || SoftInput.isSoftInputCompatMode

/** Some systems don't support WindowInsets, so use a compatibility fallback */
private fun Window.setWindowSoftInputCompatible(
    float: View? = null,
    transition: View? = float?.parent as? View,
    editText: View? = null,
    margin: Int = 0,
    onChanged: ((translationY: Float) -> Unit)? = null,
) {
    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    var shown = false
    var matchEditText = false
    decorView.viewTreeObserver.addOnGlobalLayoutListener {
        val canTransition = float != null && transition != null
        val floatBottom = if (canTransition) {
            val r = IntArray(2)
            float!!.getLocationInWindow(r)
            r[1] + float.height
        } else 0
        val decorBottom = decorView.bottom
        val rootWindowInsets =
            ViewCompat.getRootWindowInsets(decorView) ?: return@addOnGlobalLayoutListener
        val softInputHeight = rootWindowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val hasSoftInput = rootWindowInsets.isVisible(WindowInsetsCompat.Type.ime())
        val offset = (decorBottom - floatBottom - softInputHeight - margin).toFloat()
        if (hasSoftInput) {
            matchEditText = editText == null || editText.hasFocus()
            if (!shown && matchEditText) {
                transition?.translationY = offset
                onChanged?.invoke(offset)
            }
            if (editText?.hasFocus() == false) {
                transition?.translationY = 0f
                onChanged?.invoke(0f)
            }
            shown = true
        } else {
            if (shown && matchEditText) {
                transition?.translationY = 0f
                onChanged?.invoke(0f)
            }
            shown = false
        }
    }
}

/** Checks whether the system supports [WindowInsetsAnimationCompat] */
internal fun View.isSystemInsetsAnimationSupport(): Boolean {
    val windowInsetsController = ViewCompat.getWindowInsetsController(this)
    return !(windowInsetsController == null || windowInsetsController.systemBarsBehavior == 0)
}



