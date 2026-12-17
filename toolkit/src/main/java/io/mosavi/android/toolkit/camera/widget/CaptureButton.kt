package io.mosavi.android.toolkit.camera.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.LinearInterpolator
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.camera.extensions.dpToPx

class CaptureButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface ActionListener {
        fun onDown()

        fun onStartRecord()

        fun onEndRecord()

        fun onSingleTap()

        fun onDurationTooShortError()

        fun onCancelled()
    }

    var actionListener: ActionListener? = null

    private var progress: Float = 0f
    private val maxProgress: Float = 360f
    private val innerCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerArcPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var desiredWidth: Int
    private var desiredHeight: Int

    private var outerCircleRadius: Float
    private var innerCircleRadius: Float
    private var outerCircleAnimatingFactor: Float
    private var innerCircleAnimatingFactor: Float

    private var initialInnerCircleRadius: Float = 0f
    private var initialOuterCircleRadius: Float = 0f

    private var diffInnerCircleRadius: Float = 0f
    private var diffOuterCircleRadius: Float = 0f

    private var sweepAngle: Float = 0f

    private var arcRect: RectF

    private var isVideoStart: Boolean = false
    private var startTimeInMills: Long = 0
    private var endTimeInMills: Long = 0

    private var isLongPressEndCalled: Boolean = false
    private var enablePhotoTaking: Boolean = true
    private var enableVideoRecording: Boolean = true

    private var minimumVideoDuration: Long = 0L
    private var maxVideoDuration: Long = 0L

    private var divisionFactor: Float = 0f

    private var strokeWidth: Float = 0f

    /*
    * Initializing and getting the value from xml attributes define for the custom view
    * */
    init {
        val typedArray = context.theme.obtainStyledAttributes(
            attrs,
            R.styleable.CaptureButton,
            defStyleAttr,
            defStyleAttr
        )
        val defaultStrokeWidth = STROKE_WIDTH.dpToPx(context)
        strokeWidth = typedArray.getFloat(R.styleable.CaptureButton_outerCircleWidth, defaultStrokeWidth)
        outerCirclePaint.color =
            typedArray.getColor(R.styleable.CaptureButton_outerCircleColor, Color.WHITE)
        innerCirclePaint.color =
            typedArray.getColor(R.styleable.CaptureButton_innerCircleColor, Color.WHITE)
        outerArcPaint.color =
            typedArray.getColor(R.styleable.CaptureButton_progressColor, Color.GRAY)
        outerCirclePaint.strokeWidth = strokeWidth
//            typedArray.getFloat(R.styleable.CaptureButton_outerCircleWidth, STROKE_WIDTH.dpToPx(context))
        enableVideoRecording =
            typedArray.getBoolean(R.styleable.CaptureButton_enableVideoRecording, true)
        enablePhotoTaking =
            typedArray.getBoolean(R.styleable.CaptureButton_enablePhotoTaking, true)
        minimumVideoDuration = typedArray.getInteger(
            R.styleable.CaptureButton_minVideoDuration,
            DEFAULT_MINIMUM_RECORDING_TIME.toInt()
        ).toLong()
        maxVideoDuration = typedArray.getInteger(
            R.styleable.CaptureButton_maxVideoDuration,
            DEFAULT_VIDEO_RECORDING_TIME.toInt()
        ).toLong()

        typedArray.recycle()

        outerCirclePaint.style = Paint.Style.STROKE
        outerArcPaint.style = Paint.Style.STROKE
//        outerArcPaint.strokeWidth = STROKE_WIDTH.dpToPx(context)
        outerArcPaint.strokeWidth = strokeWidth * 3
        outerArcPaint.strokeCap = Paint.Cap.ROUND
        desiredWidth = 200
        desiredHeight = 200
        outerCircleRadius = 0f

        outerCircleAnimatingFactor = 0f
        innerCircleRadius = 0f
        outerCircleAnimatingFactor = 20f
        innerCircleAnimatingFactor = 20f
        arcRect = RectF()
    }

    private val progressAnimator = ObjectAnimator.ofFloat(this, "progress", 360f).apply {
        duration = maxVideoDuration
        interpolator = LinearInterpolator()
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (isVideoStart) {
                    longPressEnd()
                }
            }
        })
    }

    private var singleTapValueAnimator = ValueAnimator.ofFloat().apply {
        interpolator = AccelerateInterpolator()
        duration = 300L
        addUpdateListener {
            innerCircleRadius = it.animatedValue as Float
            invalidate()
        }
    }

    private val longPressEndAnimator = ValueAnimator.ofInt(0, 100).apply {
        duration = 500
        interpolator = AccelerateInterpolator()
        addUpdateListener { animation ->
            run {
                val value = animation.animatedValue as Int

                outerCircleRadius -= value * (diffOuterCircleRadius / 100)

                if (innerCircleRadius <= initialInnerCircleRadius)
                    innerCircleRadius -= value * divisionFactor

                if (outerCircleRadius >= initialOuterCircleRadius)
                    invalidate()
                else {
                    outerCircleRadius = initialOuterCircleRadius
                    innerCircleRadius = initialInnerCircleRadius
                    invalidate()
                    return@addUpdateListener
                }
            }
        }
    }

    private val longPressStartAnimator = ValueAnimator.ofInt(0, 100).apply {
        duration = 500
        interpolator = AccelerateInterpolator()
        addUpdateListener { animation ->
            run {
                val value = animation.animatedValue as Int
                outerCircleRadius += value * (diffOuterCircleRadius / 100)
                if (innerCircleRadius >= (width / 5f))
                    innerCircleRadius += value * (diffInnerCircleRadius / 100)
                if (outerCircleRadius <= width / 2f)
                    invalidate()
                else {
                    outerCircleRadius = width / 2f
                    invalidate()
                    return@addUpdateListener
                }
            }
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!isLongPressEndCalled) {
                    isVideoStart = true
                }
                progressAnimator.start()
            }
        })
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawCircle(
            (width / 2).toFloat(),
            (height / 2).toFloat(),
            innerCircleRadius,
            innerCirclePaint
        )
        canvas.drawCircle(
            (width / 2).toFloat(),
            (height / 2).toFloat(),
            outerCircleRadius - STROKE_WIDTH.dpToPx(context) / 2,
            outerCirclePaint
        )

        if (isVideoStart) {
            canvas.drawArc(arcRect, START_ANGLE, sweepAngle, false, outerArcPaint)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        initialOuterCircleRadius = w / 3f + STROKE_WIDTH.dpToPx(context)
        outerCircleRadius = initialOuterCircleRadius

        initialInnerCircleRadius = w / 2.8f - STROKE_WIDTH.dpToPx(context)
        innerCircleRadius = initialInnerCircleRadius
        singleTapValueAnimator.setFloatValues(
            initialInnerCircleRadius,
            w / 6f,
            initialInnerCircleRadius
        )
        val top = STROKE_WIDTH.dpToPx(context) / 2
        val right = w - STROKE_WIDTH.dpToPx(context) / 2
        arcRect.set(top, top, right, right)

        diffOuterCircleRadius = ((width / 2f) - outerCircleRadius)
        diffInnerCircleRadius = ((width / 5f - 20) - innerCircleRadius)
        divisionFactor = (diffInnerCircleRadius / 100)

    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desireW = desiredWidth + paddingLeft + paddingRight
        val desireH = desiredHeight + paddingTop + paddingBottom

        setMeasuredDimension(
            measureDimension(desireW, widthMeasureSpec),
            measureDimension(desireH, heightMeasureSpec)
        )
    }

    private fun measureDimension(desireSize: Int, measureSpec: Int): Int {
        var result: Int
        val mode = MeasureSpec.getMode(measureSpec)
        val size = MeasureSpec.getSize(measureSpec)

        if (mode == MeasureSpec.EXACTLY) {
            result = size
        } else {
            result = desireSize

            if (mode == MeasureSpec.AT_MOST) {
                result = Math.min(size, result)
            }
        }
        return result
    }


    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val detectUp = event.action == MotionEvent.ACTION_UP
        if (!gestureDetector.onTouchEvent(event) && detectUp && enableVideoRecording) {
            longPressEnd()
        }
        return true
    }
    private val gestureDetector = GestureDetector(context, object :
        GestureDetector.SimpleOnGestureListener() {
        override fun onLongPress(e: MotionEvent) {
            if (enableVideoRecording) {
                onLongPressStart()
            }
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (enablePhotoTaking) {
                onSingleTap()
                return true
            }
            return super.onSingleTapUp(e)
        }

        override fun onDown(e: MotionEvent): Boolean {
            actionListener?.onDown()
            return super.onDown(e)
        }
    })

    private fun onSingleTap() {
        actionListener?.onSingleTap()
        val tapAnimator =
            ValueAnimator.ofFloat(initialInnerCircleRadius, width / 7f, initialInnerCircleRadius)
        tapAnimator.setDuration(300L)
        tapAnimator.interpolator = AccelerateInterpolator()
        tapAnimator.addUpdateListener { animator ->
            run {
                innerCircleRadius = animator.animatedValue as Float
                invalidate()
            }
        }
        tapAnimator.start()
    }

    private fun onLongPressStart() {
        isVideoStart = false
        isLongPressEndCalled = false
        startTimeInMills = System.currentTimeMillis()
        actionListener?.onStartRecord()
        longPressStartAnimator.start()
    }

    fun cancelRecording() {
        isVideoStart = false
        isLongPressEndCalled = true
        sweepAngle = 0f
        endTimeInMills = System.currentTimeMillis()
        if (longPressStartAnimator.isRunning) {
            longPressStartAnimator.end()
        }
        progressAnimator.end()
        longPressEndAnimator.start()
        actionListener?.onCancelled()
    }

    private fun setProgress(progress: Float) {
        if (progress <= maxProgress)
            this.progress = progress
        else
            this.progress = maxProgress
        sweepAngle = (360 * this.progress / maxProgress)
        invalidate()
    }

    private fun longPressEnd() {
        isVideoStart = false
        isLongPressEndCalled = true
        sweepAngle = 0f
        endTimeInMills = System.currentTimeMillis()
        if (longPressStartAnimator.isRunning) {
            longPressStartAnimator.end()
        }
        progressAnimator.end()
        longPressEndAnimator.start()
        if (isRecordingTooShort(startTimeInMills, endTimeInMills, minimumVideoDuration)) {
            actionListener?.onDurationTooShortError()
        } else {
            actionListener?.onEndRecord()
        }

        resetTimeFields()
    }

    private fun isRecordingTooShort(start: Long, end: Long, defaultTime: Long): Boolean {
        return defaultTime > end - start
    }

    private fun resetTimeFields() {
        startTimeInMills = 0
        endTimeInMills = 0
    }

    fun setMinimumVideoDuration(recordingTime: Long) {
        minimumVideoDuration = recordingTime
    }

    fun setMaxVideoDuration(recordingTime: Long) {
        maxVideoDuration = recordingTime
        progressAnimator.duration = maxVideoDuration
    }

    fun setProgressColor(color: Int) {
        outerArcPaint.color = color
        invalidate()
    }

    fun setInnerCircleColor(color: Int) {
        innerCirclePaint.color = color
        invalidate()
    }

    fun setOuterCircleColor(color: Int) {
        outerCirclePaint.color = color
        invalidate()
    }

    fun enableVideoRecording(enableVideoRecording: Boolean) {
        this.enableVideoRecording = enableVideoRecording
    }

    fun enablePhotoTaking(enablePhotoTaking: Boolean) {
        this.enablePhotoTaking = enablePhotoTaking
    }

    fun setOuterCircleWidth(width: Float) {
        outerCirclePaint.strokeWidth = width
        invalidate()
    }

    companion object {
        private const val STROKE_WIDTH = 6f
        private const val DEFAULT_MINIMUM_RECORDING_TIME = 500L
        private const val DEFAULT_VIDEO_RECORDING_TIME = 10_000L
        private const val START_ANGLE = 270f
    }
}