package io.mosavi.android.base.ktx

import android.graphics.Color
import io.mosavi.android.base.R
import io.mosavi.android.base.util.RegexUtil
import com.hjq.toast.Toaster

/**
 * Checks whether a name contains forbidden words (the brand name and its variants; patterns are delivered via remote config).
 *
 * Used to validate user-editable names such as group / channel names and nicknames before submitting. On a match with [toast] true,
 * the shared hint [R.string.universal_mosavi_variant_not_allowed_toast] is shown automatically,
 * and true is returned so the caller can block the submission.
 *
 * @param toast whether to show the shared hint automatically on a match; defaults to true.
 * @see RegexUtil.containsForbiddenNameVariant
 */
fun String.isForbiddenNameBlocked(toast: Boolean = true): Boolean {
    val blocked = RegexUtil.containsForbiddenNameVariant(this)
    if (blocked && toast) {
        Toaster.show(R.string.universal_mosavi_variant_not_allowed_toast)
    }
    return blocked
}

/**
 * Parses color strings like `#RRGGBB` / `#AARRGGBB` (e.g. a team account name_color from the server).
 *
 * Returns null for empty, null or invalid values so the caller keeps the default color; doesn't throw.
 */
fun String?.toColorIntOrNull(): Int? =
    this?.let { runCatching { Color.parseColor(it) }.getOrNull() }
