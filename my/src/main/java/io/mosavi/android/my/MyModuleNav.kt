package io.mosavi.android.my

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.mosavi.android.base.compose.nav.Nav3EntryRegistry
import io.mosavi.android.my.settings.nav.installChannelPrivacyEntries

/**
 * Single registration entry point for the my module's Nav3 entries.
 *
 * Called once by [MyApp.onCreate] during main-process startup.
 */
object MyModuleNav {

    fun register() {
        Nav3EntryRegistry.register(
            EntryProviderScope<NavKey>::installChannelPrivacyEntries,
        )
    }
}
