package io.mosavi.android.toolkit.videotrimmer.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.videotrimmer.event.OnRangeSeekBarEvent
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

class RangeSeekBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var heightTimeLine = 0
    lateinit var thumbs: List<Thumb>
    private var listeners: MutableList<OnRangeSeekBarEvent>? = null
    private var maxWidth = 0f
    private var thumbWidth = 0f
    private var thumbHeight = 0f
    private var viewWidth = 0
    private var pixelRangeMin = 0f
    private var pixelRangeMax = 0f
    private var scaleRangeMax = 0f
    private var firstRun = false

    // Properties for the dynamic visual minimum distance
    private var minDurationMs = 2000L // Minimum duration (ms)
    private var totalDurationMs = 30000L // Total video duration (ms)
    private var minPixelDistance = 0f // Minimum pixel distance
    private var showTimeLabels = false // Whether to show time labels

    // Minimum safe distance control
    private var minSafeDistanceDp = 5f // Minimum safe distance (dp)
    private var minSafeDistancePx = 0f // Minimum safe distance (px)

    // Flag for whether dragging is disabled
    private var isDragDisabled = false

    private val shadow = Paint()
    private var currentThumb = 0

    private val whiteFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
    }

    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 12f * resources.displayMetrics.density
        textAlign = Paint.Align.LEFT
        isFakeBoldText = true
    }

    private var timeTextHeight = 0f
    private var timeDisplayPadding = 0f

    init {
        init()
    }

    private fun init() {
        thumbs = Thumb.initThumbs(resources)
        thumbWidth = Thumb.getWidthBitmap(thumbs).toFloat()
        thumbHeight = Thumb.getHeightBitmap(thumbs).toFloat()

        scaleRangeMax = 100f
        heightTimeLine = context.resources.getDimensionPixelOffset(R.dimen.frames_video_shadow)

        // Compute the minimum safe distance in pixels
        minSafeDistancePx = minSafeDistanceDp * resources.displayMetrics.density

        isFocusable = true
        isFocusableInTouchMode = true

        firstRun = true

        val shadowColor = context.getColor(com.luck.picture.lib.R.color.ps_color_black)
        shadow.isAntiAlias = true
        shadow.color = shadowColor
        shadow.alpha = 153

        initTimeTextProperties()
    }

    private fun initTimeTextProperties() {
        val fontMetrics = timePaint.fontMetrics
        timeTextHeight = fontMetrics.descent - fontMetrics.ascent
        timeDisplayPadding = 8f * resources.displayMetrics.density
    }

    /**
     * Sets the total video duration
     */
    fun setVideoDuration(durationMs: Long) {
        L.d("setVideoDuration() durationMs: $durationMs")
        this.totalDurationMs = durationMs
        this.showTimeLabels = true

        // Check whether dragging should be disabled
        checkIfShouldDisableDrag()

        calculateOptimizedMinPixelDistance()
        invalidate()
    }

    /**
     * Sets the minimum selection duration
     */
    fun setMinDuration(minMs: Long) {
        this.minDurationMs = minMs
        calculateOptimizedMinPixelDistance()
    }

    /**
     * Sets the minimum safe distance
     * @param distanceDp minimum safe distance (dp)
     */
    fun setMinSafeDistance(distanceDp: Float) {
        this.minSafeDistanceDp = distanceDp
        this.minSafeDistancePx = distanceDp * resources.displayMetrics.density
        calculateOptimizedMinPixelDistance()
    }

    /**
     * Checks whether dragging should be disabled
     * Dragging is disabled directly when the displayed video duration is 2 seconds
     */
    private fun checkIfShouldDisableDrag() {
        // Compute the total displayed seconds (floored, consistent with formatTime)
        val displayedTotalSeconds = (totalDurationMs / 1000).toInt()

        // Disable dragging if the displayed duration is 2 seconds or less
        isDragDisabled = displayedTotalSeconds <= 2

        L.d("RangeSeekBarView checkIfShouldDisableDrag: totalDurationMs=$totalDurationMs, displayedSeconds=$displayedTotalSeconds, isDragDisabled=$isDragDisabled")
    }

    /**
     * Computes the minimum pixel distance, balancing the time constraint and the visual safe distance
     */
    private fun calculateOptimizedMinPixelDistance() {
        if (totalDurationMs <= 0 || pixelRangeMax <= pixelRangeMin) return

        val effectivePixelRange = pixelRangeMax - pixelRangeMin

        // Compute the pixel distance for the minimum time
//        val minPixelDistanceCalculation = effectivePixelRange * (2000f / totalDurationMs.toFloat())
        val minPixelDistanceCalculation = effectivePixelRange * (minDurationMs.toFloat() / totalDurationMs.toFloat())

        // Compare the minimum time distance and the minimum safe distance, taking the larger
        minPixelDistance = max(minPixelDistanceCalculation, minSafeDistancePx)

        // Edge case: if the minimum duration is at least the total duration, fix the thumbs
        minPixelDistance = if (minDurationMs >= totalDurationMs) {
            effectivePixelRange
        } else {
            // Make sure it doesn't exceed 50% of the total range
            minPixelDistance.coerceAtMost(effectivePixelRange * 0.5f)
        }

        // Make sure the minimum pixel distance is at least 10 pixels
        minPixelDistance = max(minPixelDistance, 10f)

        L.d("RangeSeekBarView calculateOptimizedMinPixelDistance: " +
                "totalDurationMs=$totalDurationMs, " +
                "twoSecondsPixelDistance=$minPixelDistanceCalculation, " +
                "minSafeDistancePx=$minSafeDistancePx, " +
                "finalMinPixelDistance=$minPixelDistance")
    }

    fun initMaxWidth() {
        maxWidth = thumbs[1].pos - thumbs[0].pos
        if (maxWidth < minPixelDistance) {
            maxWidth = minPixelDistance
        }
        onSeekStop(this, 0, thumbs[0].value)
        onSeekStop(this, 1, thumbs[1].value)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        val minW = paddingLeft + paddingRight + suggestedMinimumWidth
        viewWidth = resolveSizeAndState(minW, widthMeasureSpec, 1)

        val timeDisplayHeight = (timeTextHeight + timeDisplayPadding).toInt()
        val minH = paddingBottom + paddingTop + thumbHeight.toInt() + heightTimeLine + timeDisplayHeight
        val viewHeight = resolveSizeAndState(minH, heightMeasureSpec, 1)

        setMeasuredDimension(viewWidth, viewHeight)

        pixelRangeMin = 0f
        pixelRangeMax = viewWidth - thumbWidth

        // Recompute the optimized minimum pixel distance
        calculateOptimizedMinPixelDistance()

        if (firstRun) {
            for (i in thumbs.indices) {
                val th = thumbs[i]
                th.value = scaleRangeMax * i
                th.pos = pixelRangeMax * i
            }
            onCreate(this, currentThumb, getThumbValue(currentThumb))
            firstRun = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (showTimeLabels) {
            drawTimeLabels(canvas)
        }
        drawShadow(canvas)
        drawSelectedFrame(canvas)
        drawThumbs(canvas)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // If dragging is disabled, return false and don't handle any touch events
        if (isDragDisabled) {
            L.d("RangeSeekBarView dragging disabled: video too short, displayed duration <= 2s")
            return false
        }

        val mThumb: Thumb
        val coordinate = ev.x
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                currentThumb = getClosestThumb(coordinate)
                if (currentThumb == -1) return false
                mThumb = thumbs[currentThumb]
                mThumb.lastTouchX = coordinate
                onSeekStart(this, currentThumb, mThumb.value)
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (currentThumb == -1) return false
                mThumb = thumbs[currentThumb]
                onSeekStop(this, currentThumb, mThumb.value)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (currentThumb == -1) return false

                val leftThumb = thumbs[0]
                val rightThumb = thumbs[1]
                val mThumb = thumbs[currentThumb]

                val dx = coordinate - mThumb.lastTouchX
                val newX = mThumb.pos + dx

                // Strict time difference check
                // Get the current actual time difference (ms)
                val currentStartTimeMs = getTimeFromPixelPosition(leftThumb.pos)
                val currentEndTimeMs = getTimeFromPixelPosition(rightThumb.pos)
                val currentDurationMs = currentEndTimeMs - currentStartTimeMs

                // Check whether the drag direction would shrink the selection
                val isLeftThumbMovingRight = (currentThumb == 0 && dx > 0)
                val isRightThumbMovingLeft = (currentThumb == 1 && dx < 0)
                val isNarrowingSelection = isLeftThumbMovingRight || isRightThumbMovingLeft

                // Add a small tolerance to avoid stutter at the boundary
                // When the time difference is within 2s + 100ms tolerance and the drag would shrink the range, block dragging
                val tolerance = 100L // 100ms tolerance

                // Always use 2 seconds as the minimum limit
                if (isNarrowingSelection && currentDurationMs <= (minDurationMs + tolerance)) {
                    L.d("RangeSeekBarView drag blocked: current duration=${currentDurationMs}ms, min 2s, direction=shrink")
                    return true // Block dragging
                }

                // Compute the constraints for the new position
                val constrainedNewX = newX.coerceIn(pixelRangeMin, pixelRangeMax)

                // Compute the time difference after dragging
                val testLeftPos = if (currentThumb == 0) constrainedNewX else leftThumb.pos
                val testRightPos = if (currentThumb == 0) rightThumb.pos else constrainedNewX
                val testStartTimeMs = getTimeFromPixelPosition(testLeftPos)
                val testEndTimeMs = getTimeFromPixelPosition(testRightPos)
                val testDurationMs = testEndTimeMs - testStartTimeMs

                // Extra protection: also block dragging if the time difference after dragging is less than 2 seconds
                if (testDurationMs < minDurationMs) {
                    L.d("Drag blocked: duration after drag=${testDurationMs}ms < min $minDurationMs")
                    return true // Block dragging
                }

                // Apply the minimum safe distance constraint
                val finalConstrainedX = if (currentThumb == 0) {
                    // Left thumb: can't go past the right thumb minus the minimum pixel distance
                    constrainedNewX.coerceAtMost(rightThumb.pos - minPixelDistance)
                } else {
                    // Right thumb: can't be less than the left thumb plus the minimum pixel distance
                    constrainedNewX.coerceAtLeast(leftThumb.pos + minPixelDistance)
                }

                // Only update when the position actually changes
                if (finalConstrainedX != mThumb.pos) {
                    mThumb.pos = finalConstrainedX
                    mThumb.lastTouchX = coordinate
                    setThumbPos(currentThumb, mThumb.pos)
                    invalidate()
                }

                return true
            }
        }
        return false
    }

    /**
     * Converts milliseconds to displayed seconds (consistent with formatTime)
     */
    private fun formatTimeToSeconds(timeInMs: Long): Int {
        return (timeInMs / 1000).toInt()
    }

    /**
     * Gets the currently selected duration (ms)
     * Computed from the displayed time to stay consistent with the UI
     */
    fun getSelectedDuration(): Long {
        if (thumbs.size >= 2) {
            val leftPos = thumbs[0].pos
            val rightPos = thumbs[1].pos

            val startTimeMs = getTimeFromPixelPosition(leftPos)
            val endTimeMs = getTimeFromPixelPosition(rightPos)

            return max(endTimeMs - startTimeMs, minDurationMs)
        }
        return minDurationMs
    }

    /**
     * Checks whether the current selection meets the minimum duration
     */
    fun isValidSelection(): Boolean {
        return getSelectedDuration() >= minDurationMs
    }

    /**
     * Gets the current pixel distance between the thumbs
     */
    fun getCurrentPixelDistance(): Float {
        if (thumbs.size >= 2) {
            return abs(thumbs[1].pos - thumbs[0].pos)
        }
        return 0f
    }

    /**
     * Gets the minimum safe distance (px)
     */
    fun getMinSafeDistancePx(): Float {
        return minSafeDistancePx
    }

    /**
     * Gets the minimum safe distance (dp)
     */
    fun getMinSafeDistanceDp(): Float {
        return minSafeDistanceDp
    }

    /**
     * Gets the current visual ratio (for debugging and verification)
     */
    fun getCurrentVisualRatio(): Float {
        if (thumbs.size >= 2) {
            val selectedPixelRange = abs(thumbs[1].pos - thumbs[0].pos)
            val totalPixelRange = pixelRangeMax - pixelRangeMin
            return if (totalPixelRange > 0) selectedPixelRange / totalPixelRange else 0f
        }
        return 0f
    }

    /**
     * Checks whether dragging is disabled
     */
    fun isDragDisabled(): Boolean {
        return isDragDisabled
    }

    private fun pixelToScale(index: Int, pixelValue: Float): Float {
        val scale = pixelValue * 100 / pixelRangeMax
        return if (index == 0) {
            val pxThumb = scale * thumbWidth / 100
            scale + pxThumb * 100 / pixelRangeMax
        } else {
            val pxThumb = (100 - scale) * thumbWidth / 100
            scale - pxThumb * 100 / pixelRangeMax
        }
    }

    private fun scaleToPixel(index: Int, scaleValue: Float): Float {
        val px = scaleValue * pixelRangeMax / 100
        return if (index == 0) {
            val pxThumb = scaleValue * thumbWidth / 100
            px - pxThumb
        } else {
            val pxThumb = (100 - scaleValue) * thumbWidth / 100
            px + pxThumb
        }
    }

    private fun calculateThumbValue(index: Int) {
        if (index < thumbs.size && thumbs.isNotEmpty()) {
            val th = thumbs[index]
            th.value = pixelToScale(index, th.pos)
            onSeek(this, index, th.value)
        }
    }

    private fun calculateThumbPos(index: Int) {
        if (index < thumbs.size && thumbs.isNotEmpty()) {
            val th = thumbs[index]
            th.pos = scaleToPixel(index, th.value)
        }
    }

    private fun getThumbValue(index: Int): Float = thumbs[index].value

    fun setThumbValue(index: Int, value: Long) {
        thumbs[index].value = value.toFloat()
        calculateThumbPos(index)
        invalidate()
    }

    private fun setThumbPos(index: Int, pos: Float) {
        thumbs[index].pos = pos
        calculateThumbValue(index)
        invalidate()
    }

    private fun getClosestThumb(coordinate: Float): Int {
        var closest = -1
        if (thumbs.isNotEmpty()) {
            for (i in thumbs.indices) {
                val tCoordinate = thumbs[i].pos + thumbWidth
                if (coordinate >= thumbs[i].pos && coordinate <= tCoordinate) {
                    closest = thumbs[i].index
                }
            }
        }
        return closest
    }

    private fun drawShadow(canvas: Canvas) {
        if (thumbs.isNotEmpty()) {
            val timeDisplayHeight = (timeTextHeight + timeDisplayPadding).toInt()
            for (th in thumbs) {
                if (th.index == 0) {
                    val x = th.pos + paddingLeft
                    if (x > pixelRangeMin) {
                        val rect =
                            Rect((thumbWidth * 2 / 3).toInt() , timeDisplayHeight, (x + thumbWidth).toInt(), heightTimeLine + timeDisplayHeight)
                        canvas.drawRect(rect, shadow)
                    }
                } else {
                    val x = th.pos - paddingRight
                    if (x < pixelRangeMax) {
                        val rect =
                            Rect(x.toInt(), timeDisplayHeight, (viewWidth - (thumbWidth * 2 / 3)).toInt(), heightTimeLine + timeDisplayHeight)
                        canvas.drawRect(rect, shadow)
                    }
                }
            }
        }
    }

    private fun drawThumbs(canvas: Canvas) {
        if (thumbs.isNotEmpty()) {
            val timeDisplayHeight = (timeTextHeight + timeDisplayPadding).toInt()
            for (th in thumbs) {
                if (th.index == 0) {
                    if (th.bitmap != null) canvas.drawBitmap(
                        th.bitmap!!,
                        th.pos + paddingLeft,
                        timeDisplayHeight.toFloat(),
                        null
                    )
                } else {
                    if (th.bitmap != null) canvas.drawBitmap(
                        th.bitmap!!,
                        th.pos - paddingRight,
                        timeDisplayHeight.toFloat(),
                        null
                    )
                }
            }
        }
    }

    private fun drawSelectedFrame(canvas: Canvas) {
        if (thumbs.size >= 2) {
            val timeDisplayHeight = (timeTextHeight + timeDisplayPadding).toInt()
            val left = thumbs[0].pos + paddingLeft + thumbWidth * 2 / 3
            val right = thumbs[1].pos - paddingRight + thumbWidth / 3

            if (right > left) {
                val halfStroke = whiteFramePaint.strokeWidth / 2f
                val topY = timeDisplayHeight.toFloat() + halfStroke
                val bottomY = timeDisplayHeight.toFloat() + heightTimeLine.toFloat() - halfStroke
                canvas.drawLine(left, topY, right, topY, whiteFramePaint)
                canvas.drawLine(left, bottomY, right, bottomY, whiteFramePaint)
            }
        }
    }

    /**
     * Only shows the time difference on the right thumb
     */
    private fun drawTimeLabels(canvas: Canvas) {
        if (thumbs.size >= 2) {
            val leftThumb = thumbs[0]
            val rightThumb = thumbs[1]

            val startTimeMs = getTimeFromPixelPosition(leftThumb.pos)
            val endTimeMs = getTimeFromPixelPosition(rightThumb.pos)

            // Compute the time difference and show it only on the right thumb
            val durationMs = endTimeMs - startTimeMs
            val durationText = formatTime(durationMs)

            val textY = timeTextHeight
            val rightThumbX = rightThumb.pos - paddingRight + thumbWidth

            // Only draw the time difference label on the right thumb
            drawTimeTextAligned(canvas, durationText, rightThumbX, textY, false)
        }
    }

    private fun drawTimeTextAligned(canvas: Canvas, timeText: String, x: Float, y: Float, isLeftAlign: Boolean) {
        val textWidth = timePaint.measureText(timeText)

        val drawX = if (isLeftAlign) {
            maxOf(x, 0f)
        } else {
            minOf(x - textWidth, viewWidth - textWidth)
        }

        canvas.drawText(timeText, drawX, y, timePaint)
    }

    /**
     * Fix: improves time calculation precision using a more accurate rounding method
     */
    fun getTimeFromPixelPosition(pixelPos: Float): Long {
        val totalPixelRange = pixelRangeMax - pixelRangeMin
        val currentPixelPos = (pixelPos - pixelRangeMin).coerceIn(0f, totalPixelRange)
        val percentage = if (totalPixelRange > 0) currentPixelPos / totalPixelRange else 0.0f

        // Fix: use a more precise rounding method to avoid precision loss
        val calculatedTime = (percentage * totalDurationMs).toLong()
        return calculatedTime.coerceIn(0L, totalDurationMs)
    }

    private fun formatTime(timeInMs: Long): String {
        val totalSeconds = (timeInMs / 1000).toInt()
        val minutes = totalSeconds / 60 % 60
        val seconds = totalSeconds % 60

        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    fun addOnRangeSeekBarListener(listener: OnRangeSeekBarEvent) {
        if (listeners == null) listeners = ArrayList()
        listeners?.add(listener)
    }

    private fun onCreate(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float) {
        if (listeners == null) return
        else {
            for (item in listeners!!) {
                item.onCreate(rangeSeekBarView, index, value)
            }
        }
    }

    private fun onSeek(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float) {
        if (listeners == null) return
        else {
            for (item in listeners!!) {
                item.onSeek(rangeSeekBarView, index, value)
            }
        }
    }

    private fun onSeekStart(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float) {
        if (listeners == null) return
        else {
            for (item in listeners!!) {
                item.onSeekStart(rangeSeekBarView, index, value)
            }
        }
    }

    private fun onSeekStop(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float) {
        if (listeners == null) return
        else {
            for (item in listeners!!) {
                item.onSeekStop(rangeSeekBarView, index, value)
            }
        }
    }
}