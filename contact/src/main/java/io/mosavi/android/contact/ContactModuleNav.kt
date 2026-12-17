package io.mosavi.android.contact

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.mosavi.android.base.compose.nav.Nav3EntryRegistry
import io.mosavi.android.contact.channel.nav.installChannelCreateEntries
import io.mosavi.android.contact.channel.nav.installChannelManagementEntries
import io.mosavi.android.contact.channel.nav.installChannelsEntries

/**
 * Single registration entry point for the contact module's Nav3 entries.
 *
 * Called once during main-process startup by [ContactApp] (the IApplicationLifecycle annotated with @ModuleAppAnno).
 */
object ContactModuleNav {

    fun register() {
        Nav3EntryRegistry.register(
            EntryProviderScope<NavKey>::installChannelCreateEntries,
            EntryProviderScope<NavKey>::installChannelsEntries,
            EntryProviderScope<NavKey>::installChannelManagementEntries,
        )
    }
}
