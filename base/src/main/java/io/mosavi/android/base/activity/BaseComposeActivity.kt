package io.mosavi.android.base.activity

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.mosavi.android.base.compose.ext.dismissKeyboardOnTap
import io.mosavi.android.base.compose.theme.MossColors

abstract class BaseComposeActivity : BaseRootActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(backgroundColor())
                    .then(
                        if (enableDismissKeyboardOnTap()) Modifier.dismissKeyboardOnTap() else Modifier,
                    )
                    .windowInsetsPadding(safeAreaInsets())
            ) {
                RenderContent()
            }
        }
    }

    @Composable
    protected open fun backgroundColor(): Color = MossColors.pageBg

    /** Tapping empty space clears focus and hides the soft keyboard; subclasses can override and return false to disable. */
    protected open fun enableDismissKeyboardOnTap(): Boolean = true

    @Composable
    protected open fun safeAreaInsets(): WindowInsets = WindowInsets.systemBars

    /**
     * The subclass content body. Already inside the [ColumnScope] of the top-level `Column` in onCreate:
     *
     * - A screen can be declared directly as `@Composable private fun ColumnScope.XxxScreen(...)` and
     *   called directly in [RenderContent] -- modifiers only available in ColumnScope, such as `Modifier.weight(...)` / `Modifier.align(...)`,
     *   work as expected;
     * - No need to wrap it in an extra `Column { ... }`;
     * - Child composables without a `ColumnScope` receiver don't inherit the scope automatically; declare it
     *   on the child yourself.
     */
    @Composable
    protected abstract fun ColumnScope.RenderContent()

}
