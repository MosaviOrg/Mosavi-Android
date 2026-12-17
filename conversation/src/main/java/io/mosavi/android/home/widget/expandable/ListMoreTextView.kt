package io.mosavi.android.home.widget.expandable

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.home.R
import io.mosavi.android.sdk.util.L
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * Limits the max number of lines and shows "...more" at the end
 */
class ListMoreTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = R.attr.MoreTextViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    /**
     * Whether it can collapse
     */
    private var moreCanFold: Boolean = false

    /**
     * Max number of lines
     */
    private var maxLine: Int

    /**
     * Number of collapsed lines
     */
    private var foldLine: Int

//    private val moreTextSize: Int

    /**
     * Trailing "more" text
     */
    private val moreText: String?

    /**
     * Trailing "more" text color
     */
    private val moreTextColor: Int

    /**
     * Whether the trailing "more" text is clickable
     */
    private val moreCanClick: Boolean

    private var mPaint: Paint? = null

    /**
     * Click callback for the trailing "more" text
     */
    private var onAllSpanClickListener: MyClickSpan.OnAllSpanClickListener? = null

    init {
        val array = getContext().obtainStyledAttributes(
            attrs, R.styleable.ListMoreTextView, defStyleAttr, 0
        )
        moreCanFold = array.getBoolean(R.styleable.ListMoreTextView_more_can_fold, false)
        maxLine = array.getInt(R.styleable.ListMoreTextView_more_action_text_maxLines, 10)
        foldLine = array.getInt(R.styleable.ListMoreTextView_more_action_text_fold_Lines, 2)
        moreText = array.getString(R.styleable.ListMoreTextView_more_action_text)
//        moreTextSize = array.getInteger(R.styleable.ListMoreTextView_more_action_text_size, 16)
        moreTextColor =
            array.getColor(R.styleable.ListMoreTextView_more_action_text_color, Color.BLACK)
        moreCanClick = array.getBoolean(R.styleable.ListMoreTextView_more_can_click, true)
        array.recycle()
        init()
    }

    private fun init() {
        mPaint = paint
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (moreCanFold && lineCount > maxLine) {
            try {
                // Find the last valid non-empty line
                // First find the default truncation position
                var lastValidLine = foldLine - 1
                // Search upward until a non-empty line is found
                while (lastValidLine > 0 && safeSubSequence(
                        text, layout.getLineStart(lastValidLine), layout.getLineEnd(lastValidLine)
                    ).toString().isBlank()
                ) {
                    lastValidLine--
                }
                val moreWidth = layout.paint.measureText("...$moreText")
                //If it exceeds the configured max number of lines
                val (layout, stringBuilder, sb) = clipContent(layout, lastValidLine, moreWidth)
                stringBuilder.append(sb)
                text = stringBuilder
                val calcWidth = ceil(measuredWidth + moreWidth).toInt()
                setMeasuredDimension(when {
                    calcWidth >= maxWidth - 10.dp2px() -> maxWidth
                    else -> calcWidth
                },
                    getDesiredHeight(layout, lastValidLine)
                )
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    /**
     * Truncates the content
     */
    private val maxLoopTimes = 10
    private fun clipContent(
        layout: Layout,
        lastValidLine: Int,
        moreWidth: Float
    ): Triple<Layout, SpannableStringBuilder, SpannableString> {
        var offset = 1
        // Get the effective text
        val tempText =
            safeSubSequence(text, 0, layout.getLineEnd(lastValidLine)).trimEnd { it == '\n' }
        val indexEnd = tempText.length
        val lastLineText = safeSubSequence(
            tempText, layout.getLineStart(lastValidLine), layout.getLineEnd(lastValidLine)
        ).toString()
        val lastLineWidth = layout.paint.measureText(lastLineText)
        var ssbShrink: CharSequence
        if (lastLineWidth + moreWidth > maxWidth) {//Truncate if last line width + moreText width > max width
            while (
                layout.paint.measureText(
                    safeSubSequence(tempText, indexEnd - offset, indexEnd).toString()
                ) < moreWidth
            ) {
                offset += 1
                if (offset > maxLoopTimes) {
                    break
                }
            }
            ssbShrink = safeSubSequence(tempText, 0, indexEnd - offset)
        } else {
            ssbShrink = safeSubSequence(tempText, 0, indexEnd)
        }
        ssbShrink = MessageUtil.trimIncompleteEmojiAtEnd(ssbShrink.toString())
        val stringBuilder = SpannableStringBuilder(ssbShrink)
        val sb = SpannableString("...$moreText")
        sb.setSpan(
            ForegroundColorSpan(moreTextColor), 3, sb.length,
            Spanned.SPAN_INCLUSIVE_INCLUSIVE
        )
        if (moreCanClick) {
            //Set the click listener
            sb.setSpan(
                MyClickSpan(context, onAllSpanClickListener), 3, sb.length,
                Spanned.SPAN_INCLUSIVE_INCLUSIVE
            )
        }
        return Triple(layout, stringBuilder, sb)
    }

    private fun getDesiredHeight(layout: Layout, lineCount: Int): Int {
        // Includes the bottom of the last line
        val textHeight = layout.getLineBottom(lineCount)
        // If the TextView has includeFontPadding enabled, add the top and bottom padding as well
        val extra = if (includeFontPadding) {
            // ascent is negative, descent is positive
            val fontMetrics = paint.fontMetricsInt
            (fontMetrics.bottom - fontMetrics.descent) + (fontMetrics.ascent - fontMetrics.top)
        } else {
            0
        }
        val totalHeight = textHeight + paddingTop + paddingBottom + extra
        return max(totalHeight, suggestedMinimumHeight)
    }

    /**
     * Sets the click listener for the trailing "...more"
     */
    fun setOnAllSpanClickListener(
        onAllSpanClickListener: MyClickSpan.OnAllSpanClickListener
    ) {
        this.onAllSpanClickListener = onAllSpanClickListener
    }

    fun setMoreCanFold(canFold: Boolean) {
        moreCanFold = canFold
    }

    fun setShowMaxLines(maxLines: Int) {
        maxLine = maxLines
    }

    fun setFoldLines(foldLines: Int) {
        foldLine = foldLines
    }

    private fun safeSubSequence(text: CharSequence?, startIndex: Int, endIndex: Int): CharSequence {
        if (text.isNullOrEmpty()) {
            return ""
        } else {
            val safeStart = startIndex.coerceIn(0, text.length) // Keep startIndex within the valid range
            val safeEnd = endIndex.coerceIn(safeStart, text.length) // Ensure endIndex is at least safeStart
            val clippedText = text.subSequence(safeStart, safeEnd)
            return clippedText
        }
    }

}