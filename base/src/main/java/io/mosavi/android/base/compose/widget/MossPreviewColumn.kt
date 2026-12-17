package io.mosavi.android.base.compose.widget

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
import androidx.compose.ui.tooling.preview.Preview
import io.mosavi.android.base.compose.theme.MossColors

/**
 * Root Column for `@Preview` only, visually consistent with the top-level `Column` in `BaseComposeActivity.onCreate`:
 *
 * - `fillMaxSize()`
 * - `background(...)` -- defaults to [MossColors.pageBg], matching the `BaseComposeActivity.backgroundColor()` default
 * - `windowInsetsPadding(WindowInsets.systemBars)` -- matches the `BaseComposeActivity.safeAreaInsets()` default
 *
 * Usage:
 * ```
 * @Preview
 * @Composable
 * private fun PreviewMyScreen() {
 *     MossPreviewColumn { MyScreen(...) }
 * }
 * ```
 *
 * If a screen is declared as `ColumnScope.XxxScreen()`, call it directly inside the lambda to get the [ColumnScope].
 */
@Composable
fun MossPreviewColumn(
    backgroundColor: Color = MossColors.pageBg,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .windowInsetsPadding(WindowInsets.systemBars),
        content = content,
    )
}

@Preview(showBackground = true)
@Composable
private fun PreviewMossPreviewColumn() {
    MossPreviewColumn {
        // Empty content to check the root background and insets; put the screen here in real use.
    }
}
