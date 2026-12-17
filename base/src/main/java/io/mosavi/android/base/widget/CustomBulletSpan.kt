package io.mosavi.android.base.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import android.text.style.LineHeightSpan
import androidx.core.content.ContextCompat
import io.mosavi.android.resource.R

class CustomBulletSpan(
    private val bulletRadius: Int = 4,
    private val gapWidth: Int = 24,
    private val bulletColor: Int = 0xFF000000.toInt(),
    private val paragraphSpacing: Int = 0  // Paragraph spacing
) : LeadingMarginSpan, LineHeightSpan {

    override fun getLeadingMargin(first: Boolean): Int = gapWidth

    override fun drawLeadingMargin(
        canvas: Canvas,
        paint: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence?,
        start: Int,
        end: Int,
        first: Boolean,
        layout: android.text.Layout?
    ) {
        if (first) {
            val oldStyle = paint.style
            val oldColor = paint.color
            paint.style = Paint.Style.FILL
            paint.color = bulletColor

            val yPosition = (top + bottom) / 2f
            val xPosition = x + dir * (gapWidth / 3f)
            canvas.drawCircle(xPosition, yPosition, bulletRadius.toFloat(), paint)

            paint.style = oldStyle
            paint.color = oldColor
        }
    }

    override fun chooseHeight(
        text: CharSequence?,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: Paint.FontMetricsInt
    ) {
        // Only add spacing on the last line of a paragraph (the line containing the newline)
        if (text != null && end > 0 && end <= text.length && text[end - 1] == '\n') {
            fm.descent += paragraphSpacing
        }
    }
}

fun makeBulletAttributedText(
    context: Context,
    lines: List<String>,
    lineSpacing: Int = 8  // Default 8dp spacing
): SpannableStringBuilder {
    val result = SpannableStringBuilder()
    val bulletColor = ContextCompat.getColor(context, R.color.text_color_secondary)
    val bulletRadius = context.resources.getDimensionPixelSize(R.dimen.bullet_radius)
    val gapWidth = context.resources.getDimensionPixelSize(R.dimen.bullet_gap)
    val lineSpacingPx = (lineSpacing * context.resources.displayMetrics.density).toInt()

    lines.forEachIndexed { index, line ->
        val start = result.length
        val text = if (index == lines.lastIndex) line else "$line\n"
        result.append(text)
        val end = result.length

        // No spacing on the last line
        val spacing = if (index == lines.lastIndex) 0 else lineSpacingPx

        result.setSpan(
            CustomBulletSpan(bulletRadius, gapWidth, bulletColor, spacing),
            start,
            end,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    return result
}

