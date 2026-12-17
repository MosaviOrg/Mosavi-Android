package io.mosavi.android.moments.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.model.KeyPath
import com.airbnb.lottie.value.LottieFrameInfo
import com.airbnb.lottie.value.LottieValueCallback
import io.mosavi.android.moments.R
import io.mosavi.android.resource.LottieAssetNames

/** A like icon whose animation is triggered by a local click, never by data binding. */
class MomentsLikeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private var postId: String? = null
    private var liked = false
    private var playing = false
    private var animationFailed = false
    private val icon = AppCompatImageView(context)
    private val animation = LottieAnimationView(context)

    init {
        clipChildren = false
        clipToPadding = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(icon, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(animation, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        animation.apply {
            visibility = INVISIBLE
            // The 26-unit canvas includes padding around a 15.725-unit-wide thumb.
            // Match the existing 14dp icon without changing button spacing.
            scaleX = 26f / 15.725f
            scaleY = scaleX
            repeatCount = 0
            setFailureListener {
                animationFailed = true
                stopAnimation()
            }
            addLottieOnCompositionLoadedListener {
                val color = ContextCompat.getColor(
                    context, io.mosavi.android.resource.R.color.text_color_placeholder,
                )
                addValueCallback(
                    KeyPath("thumb-outline", "Thumb", "Fill"),
                    LottieProperty.COLOR,
                    LottieValueCallback(Color.rgb(Color.red(color), Color.green(color), Color.blue(color))),
                )
                addValueCallback(
                    KeyPath("thumb-outline"),
                    LottieProperty.OPACITY,
                    object : LottieValueCallback<Int>() {
                        override fun getValue(frameInfo: LottieFrameInfo<Int>): Int =
                            if (frameInfo.startValue == 0) 0 else Color.alpha(color) * 100 / 255
                    },
                )
            }
            addAnimatorListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animator: Animator) {
                    playing = false
                    showStaticIcon()
                }
            })
            setAnimation(LottieAssetNames.MOMENTS_LIKE)
        }
        showStaticIcon()
    }

    fun bind(postId: String, isLiked: Boolean) {
        val shouldStop = this.postId != postId || (liked && !isLiked)
        this.postId = postId
        liked = isLiked
        if (shouldStop) {
            stopAnimation()
        } else if (!playing) {
            showStaticIcon()
        }
    }

    fun playLikeAnimation() {
        if (playing || liked || animationFailed || !isAttachedToWindow) return
        playing = true
        icon.visibility = INVISIBLE
        animation.visibility = VISIBLE
        animation.progress = 0f
        animation.playAnimation()
    }

    private fun stopAnimation() {
        playing = false
        animation.cancelAnimation()
        showStaticIcon()
    }

    private fun showStaticIcon() {
        icon.setImageResource(if (liked) R.drawable.icon_moments_liked else R.drawable.icon_moments_like)
        icon.visibility = VISIBLE
        animation.visibility = INVISIBLE
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }
}
