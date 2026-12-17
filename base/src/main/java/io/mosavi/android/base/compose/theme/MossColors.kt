package io.mosavi.android.base.compose.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import io.mosavi.android.resource.R

object MossColors {

    val pageBg: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.bg_color_page)

    val containerBg: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.bg_color_container)

    val containerActiveBg: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.bg_color_container_active)

    val secondaryContainerBg: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.bg_color_secondarycontainer)

    val bgSelect: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.bg_color_select)

    val componentStroke: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.component_stroke)

    val textPrimary: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.text_color_primary)

    val textSecondary: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.text_color_secondary)

    val textPlaceholder: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.text_color_placeholder)

    val textDisabled: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.text_color_disabled)

    // Clickable text / link color: blue_2 in light mode, blue_1 in dark mode
    val textMoments: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.text_color_moments)

    val brand: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.brand_color)

    val brandDisabled: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.brand_color_disabled)

    val brand4: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.brand_4)

    val brand7: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.brand_7)

    val error: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.error_color)

    val white1: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.white_1)

    val gray1: Color
        @Composable @ReadOnlyComposable
        get() = colorResource(R.color.gray_1)
}
