package io.mosavi.android.base.compose.ext

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import io.mosavi.android.sdk.model.res.SearchHighlight
import io.mosavi.android.sdk.model.res.SearchHighlightRange

/**
 * Renders [text] in [color] over the server-returned match ranges [ranges]. Shared by member search / blocklist search / channel search.
 *
 * The highlight color isn't hard-coded here: the caller (composable context) passes a theme color (e.g. `MossColors.error`), matching Figma's #D54941.
 * Ranges are `[start, end)` (start inclusive, end exclusive, by char index). Handled robustly: out-of-bounds ranges are clamped to `[0, text.length]`,
 * empty / reversed ranges are dropped, ranges are sorted by `start`, and ranges overlapping the previous one are skipped to avoid misalignment. Returns plain text when there are no valid ranges.
 */
fun highlightRanges(
    text: String,
    ranges: List<SearchHighlightRange>,
    color: Color,
): AnnotatedString {
    if (text.isEmpty() || ranges.isEmpty()) return AnnotatedString(text)
    val valid = ranges
        .mapNotNull { r ->
            val start = r.start.coerceIn(0, text.length)
            val end = r.end.coerceIn(0, text.length)
            if (start < end) start to end else null
        }
        .sortedBy { it.first }
    if (valid.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var idx = 0
        for ((start, end) in valid) {
            if (start < idx) continue // Overlaps an already rendered segment; skip to avoid index misalignment
            if (start > idx) append(text.substring(idx, start))
            withStyle(SpanStyle(color = color)) { append(text.substring(start, end)) }
            idx = end
        }
        if (idx < text.length) append(text.substring(idx))
    }
}

/**
 * Takes the match ranges for [field] (e.g. [io.mosavi.android.sdk.model.res.SearchHighlightField]) from the server [highlights]
 * and renders them in [text]; returns the original text if the field has no matches.
 */
fun highlightField(
    text: String,
    field: String,
    highlights: List<SearchHighlight>,
    color: Color,
): AnnotatedString {
    val ranges = highlights.firstOrNull { it.field == field }?.ranges ?: return AnnotatedString(text)
    return highlightRanges(text, ranges, color)
}
