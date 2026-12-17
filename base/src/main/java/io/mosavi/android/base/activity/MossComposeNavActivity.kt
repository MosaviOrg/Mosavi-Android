package io.mosavi.android.base.activity

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import io.mosavi.android.base.compose.nav.LocalNavigator
import io.mosavi.android.base.compose.nav.Nav3EntryRegistry
import io.mosavi.android.base.compose.nav.Nav3Launcher
import io.mosavi.android.base.compose.nav.Navigator

/**
 * Generic Compose Nav3 container Activity. A concrete class launched directly by [Nav3Launcher]; no subclassing needed.
 *
 * Behavior:
 * - Horizontal slide push / pop animations; predictive back is the same as pop
 * - System back: pop when stack depth > 1, otherwise finish
 *
 * Cross-module navigation inside a composable screen -> get [LocalNavigator] and call `go(key)`.
 */
class MossComposeNavActivity : BaseRootActivity() {

    private val startKey: NavKey by lazy { Nav3Launcher.readStartKey(intent) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RenderContent()
        }
    }

    @Composable
    fun RenderContent() {
        val backStack = rememberNavBackStack(startKey)
        val navigator = remember(backStack) { Navigator(backStack) }
        CompositionLocalProvider(LocalNavigator provides navigator) {
            NavDisplay(
                backStack = backStack,
                onBack = { if (!navigator.back()) finish() },
                transitionSpec = {
                    slideInHorizontally(tween(ANIM_MS)) { it } togetherWith
                            slideOutHorizontally(tween(ANIM_MS)) { -it / 3 }
                },
                popTransitionSpec = {
                    slideInHorizontally(tween(ANIM_MS)) { -it / 3 } togetherWith
                            slideOutHorizontally(tween(ANIM_MS)) { it }
                },
                predictivePopTransitionSpec = {
                    slideInHorizontally(tween(ANIM_MS)) { -it / 3 } togetherWith
                            slideOutHorizontally(tween(ANIM_MS)) { it }
                },
                entryProvider = entryProvider {
                    Nav3EntryRegistry.installAll(this, navigator)
                },
            )
        }
    }

    private companion object {
        const val ANIM_MS = 300
    }
}
