package io.mosavi.android.base.compose.nav

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.mosavi.android.base.compose.nav.Nav3EntryRegistry.register

/**
 * DSL receiver for feature modules to register their screen entries.
 *
 * - `this` is an [EntryProviderScope]; declare each route inside with `entry<RouteX> { ... }`
 * - The [Navigator] parameter is used to navigate / go back between screens inside an entry
 */
typealias EntryInstaller = EntryProviderScope<NavKey>.(Navigator) -> Unit

/**
 * Global Nav3 entry registry. Each feature module calls [register] at app startup to contribute its entries,
 * which [io.mosavi.android.base.activity.MossComposeNavActivity] installs together in setContent.
 */
object Nav3EntryRegistry {

    private val installers = mutableListOf<EntryInstaller>()

    /** Feature modules register their entries at app startup. Don't register the same installer twice. */
    fun register(vararg installers: EntryInstaller) {
        Nav3EntryRegistry.installers += installers
    }

    internal fun installAll(scope: EntryProviderScope<NavKey>, navigator: Navigator) {
        installers.forEach { scope.it(navigator) }
    }
}
