package io.mosavi.android.base.compose.nav

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey

/**
 * Cross-module Compose navigation entry point. Wraps [NavBackStack] and exposes [go] / [back].
 *
 * Only constructed by [io.mosavi.android.base.activity.MossComposeNavActivity];
 * composable screens get it via [LocalNavigator].
 */
class Navigator internal constructor(
    val backStack: NavBackStack<NavKey>,
) {

    /** Pushes the next screen. */
    fun go(key: NavKey) {
        backStack.add(key)
    }

    /** Pops the top; returns false when stack depth <= 1, meaning the caller must handle it (usually finish the Activity). */
    fun back(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeLastOrNull()
        return true
    }
}
