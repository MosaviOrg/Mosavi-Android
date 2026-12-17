package io.mosavi.android.base.compose.widget

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors

@Composable
fun NegativeButton(
    titleRes: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bgContainerColor = MossColors.white1
    val normalColor = MossColors.brand
    val disableColor = MossColors.brandDisabled
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .height(40.dp),
        shape = RoundedCornerShape(4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = normalColor,
            disabledContainerColor = disableColor,
        ),
        enabled = enabled,
    ) {
        Text(
            text = stringResource(titleRes),
            color = bgContainerColor,
            fontSize = 16.sp,
        )
    }
}