package io.mosavi.android.base.ktx

import androidx.fragment.app.Fragment

/**
 * Check if Fragment is in active state and safe to access Context
 * @return true if Fragment is active and safe to operate
 */
fun Fragment.isFragmentActive(): Boolean {
    return isAdded && !isDetached && !isRemoving
}

/**
 * Check if Fragment is in inactive state
 * @return true if Fragment is detached or being removed
 */
fun Fragment.isFragmentInactive(): Boolean {
    return !isAdded || isDetached || isRemoving
}

/**
 * Execute code block safely, only when Fragment is active
 * @param block code block to execute
 */
inline fun Fragment.runIfActive(block: () -> Unit) {
    if (isFragmentActive()) {
        block()
    }
}