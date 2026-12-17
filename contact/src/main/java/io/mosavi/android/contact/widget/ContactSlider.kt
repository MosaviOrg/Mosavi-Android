package io.mosavi.android.contact.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.view.marginTop
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.getDimension
import io.mosavi.android.base.util.getDimensionPixelSize
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible

class ContactSlider : View {

    private var marks = mutableListOf<String>()

    companion object {
        const val DEFAULT_MARK = "*"
    }

    private var onTouchingLetterChangedListener: (letter: String) -> Unit = {}

    private var chooseIndex = -1
    private var hint: TextView? = null
    private val txtColor =
        context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder)
    private val circleRadius =
        context.getDimension(io.mosavi.android.resource.R.dimen.font_body_extra_small)
    private val pressTxtColor =
        lazy { context.getColor(io.mosavi.android.resource.R.color.white_1) }

    private val letterHeight =
        lazy { context.getDimensionPixelSize(io.mosavi.android.resource.R.dimen.contact_letter_height) }


    private var viewWidth = 0
    private var viewHeight = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewWidth = w
        viewHeight = h
    }

    private val paint = Paint().apply {
        isAntiAlias = true
        isDither = true
        setColor(txtColor)
        textSize = circleRadius
    }

    private val selectPaint = Paint().apply {
        isAntiAlias = true
        isDither = true
        setColor(context.getColor(io.mosavi.android.resource.R.color.brand_7))
    }

    private val searchBitmap: Bitmap? =
        getBitmap(io.mosavi.android.resource.R.drawable.ic_contact_slider_search)

    private fun getBitmap(@DrawableRes drawableRes: Int): Bitmap? {
        val drawable = resources.getDrawable(drawableRes) ?: return null
        val canvas = Canvas()
        val bitmap = Bitmap.createBitmap(
            drawable.intrinsicWidth, drawable.intrinsicHeight, Bitmap.Config.ARGB_8888
        )
        canvas.setBitmap(bitmap)
        drawable.setBounds(0, 0, drawable.intrinsicWidth, drawable.intrinsicHeight)
        drawable.draw(canvas)
        return bitmap
    }

    fun setOnTouchingLetterChangedListener(onTouchingLetterChangedListener: (letter: String) -> Unit) {
        this.onTouchingLetterChangedListener = onTouchingLetterChangedListener
    }

    constructor(context: Context?) : super(context)
    constructor(context: Context?, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context?, attrs: AttributeSet?, defStyle: Int) : super(
        context, attrs, defStyle
    )

    fun setIndexHint(hint: TextView?) {
        this.hint = hint
    }

    fun setCurrentLetter(letter: String) {
        chooseIndex = marks.indexOf(letter)
        invalidate()
    }

    fun setMarks(marks: MutableList<String>) {
        this.marks = marks
        this.marks.add(0, DEFAULT_MARK)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val height = viewHeight
        val width = viewWidth
        if (height == 0 || marks.isEmpty()) return
        val singleHeight = height / (marks.size + 1)
        for (i in marks.indices) {
            val txtSizeHalf = paint.measureText(marks[i]) / 2
            val xPos = width / 2 - txtSizeHalf
            val yPos = (singleHeight * i + singleHeight).toFloat()
            if (i == chooseIndex && i != 0) {
                paint.setColor(pressTxtColor.value)
                canvas.drawCircle(
                    width / 2.0f,
                    yPos - txtSizeHalf,
                    circleRadius * 2 / 3,
                    selectPaint
                )
                hint?.let {
                    it.text = marks[chooseIndex]
                    it.translationY = yPos - txtSizeHalf + marginTop - letterHeight.value / 2f
                }
            } else {
                paint.setColor(txtColor)
            }
            if (i == 0 && searchBitmap != null) {
                canvas.drawBitmap(searchBitmap, 3f.dp2px(), singleHeight / 2f, paint)
            } else {
                canvas.drawText(marks[i], xPos, yPos, paint)
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.action

        val y = event.y

        val oldChoose = chooseIndex

        val c = (y / viewHeight * marks.size).toInt()
        when (action) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                invalidate()
                hint?.gone()
            }

            else -> {
                if (oldChoose != c) {
                    if (c >= 0 && c < marks.size) {
                        chooseIndex = c
                        hint?.visible(chooseIndex != 0)
                        invalidate()
                        onTouchingLetterChangedListener.invoke(marks[chooseIndex])
                    }
                }
            }
        }
        return true
    }

}