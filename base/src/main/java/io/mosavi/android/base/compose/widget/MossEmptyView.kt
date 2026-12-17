package io.mosavi.android.base.compose.widget

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.resource.R

/**
 * Empty state for lists / pages, modeled on [io.mosavi.android.base.widget.EmptyView]:
 * top spacing + centered illustration + centered hint text.
 */
@Composable
fun MossEmptyView(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes img: Int = R.drawable.ic_empty,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(68.dp))
        Image(
            painter = painterResource(img),
            contentDescription = null,
        )
        Text(
            text = text,
            color = MossColors.textPlaceholder,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
