package io.mosavi.android.base.compose.ext

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Responds to clicks like [Modifier.clickable], but without ripple or any pressed visual feedback.
 *
 * Equivalent to:
 * ```
 * .clickable(
 *     interactionSource = remember { MutableInteractionSource() },
 *     indication = null,
 *     onClick = { ... },
 * )
 * ```
 *
 * For designs that require "no feedback on press" (e.g. list items on the channel members page).
 */
@Composable
fun Modifier.noRippleClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = clickable(
    enabled = enabled,
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    onClick = onClick,
)

/**
 * Hides the soft keyboard when tapping outside an input field.
 *
 * Receives the press in the Initial pass ahead of children (parents go first in that pass) and calls [androidx.compose.ui.focus.FocusManager.clearFocus]
 * to end the input session and hide the keyboard; the event isn't consumed, so child clicks / scrolling work as usual. Just attach it to the screen root Modifier;
 * tapping any non-input area (Button / list item / blank space) triggers it, while tapping a TextField focuses it and brings the keyboard back as usual.
 */
@Composable
fun Modifier.dismissKeyboardOnTap(): Modifier {
    val focusManager = LocalFocusManager.current
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            focusManager.clearFocus()
        }
    }
}
