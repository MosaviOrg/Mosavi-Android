package io.mosavi.android.service_interface

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/**
 * Appearance (title + icon) of an entry menu item exposed by a feature module.
 * Filled in by the provider module; callers only render it. If the provider isn't part of the build, the Service is unavailable and the entry is hidden.
 */
data class MenuEntry(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
)
