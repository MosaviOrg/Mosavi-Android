package io.mosavi.android.my.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import io.mosavi.android.base.util.dp2px
import com.google.android.material.slider.Slider

class TextSizeSlider(context: Context, attrs: AttributeSet? = null) : Slider(context, attrs) {

    private val stepSize = 6

    private val ticksPaint = Paint().apply {
        setColor(resources.getColor(io.mosavi.android.resource.R.color.text_size_slider))
        strokeWidth = 1.5f.dp2px()
        return@apply
    }

    private fun maybeDrawTicks(canvas: Canvas) {
        val middleHeight = ((height - paddingTop - paddingBottom) / 2).toFloat()
        val startX = ((width - trackWidth) / 2).toFloat()
        val step = trackWidth / stepSize
        val gap = 4.dp2px()
        for (i in 0..stepSize) {
            val x = (step * i) + startX
            canvas.drawLine(
                x, middleHeight - gap, x, middleHeight + gap, ticksPaint
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        maybeDrawTicks(canvas)
        super.onDraw(canvas)
    }

}