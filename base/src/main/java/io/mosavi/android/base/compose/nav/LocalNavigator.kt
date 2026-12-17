package io.mosavi.android.base.compose.nav

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * CompositionLocal for the current Nav3 container's [Navigator]. Composable screens use it for cross-module navigation.
 *
 * Only available inside the [io.mosavi.android.base.activity.MossComposeNavActivity] render tree.
 */
val LocalNavigator = staticCompositionLocalOf<Navigator> {
    error("LocalNavigator not provided. Did you launch via Nav3Launcher / inside MossComposeNavActivity?")
}
