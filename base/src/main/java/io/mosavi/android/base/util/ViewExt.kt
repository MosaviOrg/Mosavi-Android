package io.mosavi.android.base.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.InputFilter
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewTreeObserver.OnGlobalLayoutListener
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import coil.annotation.ExperimentalCoilApi
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.imageLoader
import coil.load
import coil.request.CachePolicy
import coil.request.Disposable
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import coil.size.Scale
import coil.size.Size
import coil.transform.RoundedCornersTransformation
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.util.FileUtils.tryReadCoilCacheFile
import io.mosavi.android.base.util.coil.CoilUtils
import io.mosavi.android.resource.LottieAssetNames
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.model.getStr
import com.google.android.material.badge.BadgeDrawable
import com.google.android.material.badge.BadgeUtils
import com.google.android.material.badge.ExperimentalBadgeUtils
import java.text.BreakIterator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

fun View.visible(isVisible: Boolean) {
    visibility = if (isVisible) View.VISIBLE else View.GONE
}

fun View.visible() {
    visibility = View.VISIBLE
}

fun View.gone() {
    visibility = View.GONE
}

fun View.invisible() {
    visibility = View.INVISIBLE
}


fun ImageView.avatarRectangle(url: String?) {
    avatar(null, url, corner = 0f)
}

@kotlin.OptIn(ExperimentalCoilApi::class)
fun ImageView.avatar(pubkey: String?, url: Any?, size: Size? = null, corner: Float = 4f) {
    pubkey?.let { pk ->
        RelaySubscribeManager.fetchProfile(pk)
    }
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists() && file.length() > 0) {
        load(file) {
            scale(Scale.FILL)
            if (size != null) {
                size(size)
            }
            if (corner > 0) {
                transformations(RoundedCornersTransformation(corner.dp2px()))
                error(R.drawable.ic_avatar_default)
                placeholder(R.drawable.ic_avatar_default)
            } else {
                error(R.drawable.ic_avatar_default_rectangle)
                placeholder(R.drawable.ic_avatar_default_rectangle)
            }
        }
        return
    }
    load(url) {
        scale(Scale.FILL)
        if (size != null) {
            size(size)
        }
        if (corner > 0) {
            transformations(RoundedCornersTransformation(corner.dp2px()))
            error(R.drawable.ic_avatar_default)
            placeholder(R.drawable.ic_avatar_default)
        } else {
            error(R.drawable.ic_avatar_default_rectangle)
            placeholder(R.drawable.ic_avatar_default_rectangle)
        }
    }
}

fun ImageView.avatarGroup(url: Any?) {
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists() && file.length() > 0) {
        load(file) {
            scale(Scale.FILL)
            transformations(RoundedCornersTransformation(4f.dp2px()))
            error(R.drawable.ic_default_group)
            placeholder(R.drawable.ic_default_group)
        }
        return
    }
    load(url) {
        scale(Scale.FILL)
        transformations(RoundedCornersTransformation(4f.dp2px()))
        error(R.drawable.ic_default_group)
        placeholder(R.drawable.ic_default_group)
    }
}

fun ImageView.avatarChannel(url: Any?) {
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists() && file.length() > 0) {
        load(file) {
            scale(Scale.FILL)
            transformations(RoundedCornersTransformation(4f.dp2px()))
            error(R.drawable.ic_channel_default)
            placeholder(R.drawable.ic_channel_default)
        }
        return
    }
    load(url) {
        scale(Scale.FILL)
        transformations(RoundedCornersTransformation(4f.dp2px()))
        error(R.drawable.ic_channel_default)
        placeholder(R.drawable.ic_channel_default)
    }
}

@kotlin.OptIn(ExperimentalCoilApi::class)
fun ImageView.uniLoad(
    url: String?, size: Size?, callback: (ImageRequest.Builder) -> Unit
): Disposable {
    val decode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoderDecoder.Factory()
    } else {
        GifDecoder.Factory()
    }
    val imageRequestBuilder =
        ImageRequest.Builder(context).bitmapConfig(Bitmap.Config.ARGB_8888).decoderFactory(decode)
            .memoryCachePolicy(CachePolicy.ENABLED).diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED).scale(Scale.FILL).data(url)
            .allowConversionToBitmap(false).target(this)
    size?.let {
        imageRequestBuilder.size(size)
    }
    callback.invoke(imageRequestBuilder)
    val request = imageRequestBuilder.build()
    return context.imageLoader.enqueue(request)
}

/**
 * @param url image URL
 * @param ignoreError whether to ignore errors and not load the error image
 * @param onLoadSuccess load success callback
 */
fun ImageView.conversationLoad(
    url: String?,
    ignoreError: Boolean? = null,
    onLoadSuccess: ((Drawable) -> Unit)? = null
) {
    conversationLoad(url, null, null, ignoreError, onLoadSuccess)
}

@kotlin.OptIn(ExperimentalCoilApi::class)
fun ImageView.placeHolderLoad(
    @DrawableRes placeHolder: Int,
    url: String
) {
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists()) {
        this.scaleType = ImageView.ScaleType.CENTER_CROP
        load(file) {}
        return
    }
    val decode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoderDecoder.Factory()
    } else {
        GifDecoder.Factory()
    }
    val imageRequestBuilder =
        ImageRequest.Builder(context).bitmapConfig(Bitmap.Config.ARGB_8888)
            .decoderFactory(decode)
            .memoryCachePolicy(CachePolicy.ENABLED).diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED).scale(Scale.FILL).data(url)
            .placeholder(placeHolder)
            .allowConversionToBitmap(false).target(this)
    val request = imageRequestBuilder.build()
    context.imageLoader.enqueue(request)
}


val imgCorner = 4f.dp2px()

internal fun mossFileRequestHeaders(fileKey: String?): Map<String, String> {
    return if (fileKey.isNullOrEmpty()) {
        emptyMap()
    } else {
        mapOf(CoilUtils.HEADER_MOSS_FILE_KEY to fileKey)
    }
}

fun ImageView.conversationLoad(
    url: String?,
    size: Size?,
    fileKey: String? = null,
    ignoreError: Boolean? = null,
    onLoadSuccess: ((Drawable) -> Unit)? = null
) {
    uniLoad(url, size) { builder ->
        mossFileRequestHeaders(fileKey).forEach { (key, value) ->
            builder.setHeader(key, value)
        }
        builder.videoFrameMillis(1000)
        builder.transformations(RoundedCornersTransformation(imgCorner))
        imageListener(builder, this, ignoreError, onLoadSuccess)
    }
}

/**
 * Attaches `X-MOSS-FILE-KEY` to a Coil request when [fileKey] is non-empty and [data] is a remote http url (not for local
 * File / content uris), triggering the decrypt interceptor; headers don't affect the disk cache key, which is still the url.
 */
fun ImageRequest.Builder.mossFileKeyHeader(
    data: Any?,
    fileKey: String?,
): ImageRequest.Builder {
    if (data is String && data.startsWith("http") && !fileKey.isNullOrEmpty()) {
        setHeader(CoilUtils.HEADER_MOSS_FILE_KEY, fileKey)
    }
    return this
}

/**
 * Unified "encryption-aware" Coil loading for previews / video covers.
 * - [data] is a remote http url and [fileKey] is non-empty: attach the header via [mossFileKeyHeader] to go through the decrypt interceptor,
 *   sharing the same disk cache as the conversation list (key is still the url), so cache misses decrypt correctly and never fetch ciphertext as plaintext.
 * - [data] is a local File / content uri: no header.
 * - When an http url fails to load, clear the corresponding poisoned cache ([CoilUtils.evictDiskCache]).
 */
fun ImageView.mossFileLoad(
    data: Any?,
    fileKey: String? = null,
    crossfade: Boolean = true,
    onSuccess: (() -> Unit)? = null,
    onError: ((Throwable?) -> Unit)? = null,
): Disposable {
    val httpUrl = (data as? String)?.takeIf { it.startsWith("http") }
    return load(data) {
        mossFileKeyHeader(data, fileKey)
        crossfade(crossfade)
        listener(
            onSuccess = { _, _ -> onSuccess?.invoke() },
            onError = { _, result ->
                httpUrl?.let { CoilUtils.evictDiskCache(it) }
                onError?.invoke(result.throwable)
            },
        )
    }
}

/**
 * Unified media loading entry: pass "raw address + fileKey + whether chunked"; [MossMediaResolver] resolves the
 * load data and cache key, then the same [mossFileLoad] path is used (header / poisoned cache cleanup).
 * When the load source is empty no request is made and [onError] is called directly.
 */
fun ImageView.mossMediaLoad(
    rawPath: String?,
    fileKey: String?,
    chunked: Boolean,
    size: Size? = null,
    crossfade: Boolean = true,
    onSuccess: (() -> Unit)? = null,
    onError: ((Throwable?) -> Unit)? = null,
): Disposable? {
    val data = MossMediaResolver.resolve(rawPath, fileKey, chunked).data
    if (data.isNullOrEmpty()) {
        onError?.invoke(null)
        return null
    }
    val httpUrl = data.takeIf { it.startsWith("http") }
    return load(data) {
        mossFileKeyHeader(data, fileKey)
        size?.let { size(it) }
        crossfade(crossfade)
        listener(
            onSuccess = { _, _ -> onSuccess?.invoke() },
            onError = { _, result ->
                httpUrl?.let { CoilUtils.evictDiskCache(it) }
                onError?.invoke(result.throwable)
            },
        )
    }
}

fun ImageView.mossMediaLoad(
    ref: MossMediaRef,
    size: Size? = null,
    crossfade: Boolean = true,
    onSuccess: (() -> Unit)? = null,
    onError: ((Throwable?) -> Unit)? = null,
): Disposable? = mossMediaLoad(
    rawPath = ref.rawPath,
    fileKey = ref.fileKey,
    chunked = ref.chunked,
    size = size,
    crossfade = crossfade,
    onSuccess = onSuccess,
    onError = onError,
)


fun ImageView.momentsLoad(
    url: String?,
    size: Size? = null,
    onLoadSuccess: ((Drawable) -> Unit)? = null,
    onLoadError: (() -> Unit)? = null,
) {
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists()) {
        this.scaleType = ImageView.ScaleType.CENTER_CROP
        load(file) {
            scale(Scale.FILL)
            if (size != null) size(size)
            listener(
                onSuccess = { req, res ->
                    onLoadSuccess?.invoke(res.drawable)
                })
        }
    } else {
        uniLoad(url, size) { builder ->
            imageListener(builder, this@momentsLoad, null, onLoadSuccess, onLoadError)
        }
    }
}

fun ImageView.momentsLocalLoad(url: String?) {
    load(url) {
        scale(Scale.FILL)
        scaleType = ImageView.ScaleType.CENTER_CROP
        error(R.drawable.ic_error_placeholder)
    }
}

@kotlin.OptIn(ExperimentalCoilApi::class)
fun LottieAnimationView.conversationAnimLoad(
    url: String?,
    size: Size?,
    onLoadSuccess: () -> Unit,
    onLoadError: (() -> Unit)? = null,
    /**
     * If non-empty, it's attached to the Coil request as the X-MOSS-FILE-KEY header,
     * which the decrypt interceptor in App.initCoil() recognizes to stream-decrypt the response body.
     * On a Coil DiskCache hit, it skips the network and decryption and reads the cached file directly.
     */
    fileKey: String? = null,
) {
    // Skip when the same url is already loaded or loading: rebinding the item (e.g. notifyItemChanged triggered by writing burnAt) would cancel
    // the unfinished download and restart it, and unfinished requests aren't cached, so the same thumbnail would be requested over and over. Clear the marker on failure so it can retry.
    val tagKey = io.mosavi.android.base.R.id.conversation_anim_load_url
    if (url != null && getTag(tagKey) == url) return
    setTag(tagKey, url)
    // Only clear our own marker: when the url changes, the old request's onCancel fires after the new marker is written and must not clear it
    val clearTag = { if (getTag(tagKey) == url) setTag(tagKey, null) }
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists()) {
        this.scaleType = ImageView.ScaleType.CENTER_CROP
        load(file) {
            scale(Scale.FILL)
            if (size != null)
                size(size)
            listener(
                onSuccess = { _, _ ->
                    onLoadSuccess.invoke()
                }, onError = { _, _ ->
                    clearTag()
                    this@conversationAnimLoad.scaleType = ImageView.ScaleType.CENTER_INSIDE
                    this@conversationAnimLoad.setImageResource(R.drawable.ic_error_placeholder)
                    CoilUtils.evictDiskCache(url)
                    onLoadError?.invoke()
                }
            )
        }
    } else {
        uniLoad(url, size) { builder ->
            mossFileRequestHeaders(fileKey).forEach { (key, value) ->
                builder.setHeader(key, value)
            }
            // onLoadError fires on both onError and onCancel
            imageListenerByLottie(builder, this@conversationAnimLoad, onLoadSuccess) {
                clearTag()
                onLoadError?.invoke()
            }
        }
    }
}

@kotlin.OptIn(ExperimentalCoilApi::class)
fun LottieAnimationView.momentsAnimLoad(
    url: String?,
    size: Size? = null,
    onLoadSuccess: (() -> Unit)? = null,
    onLoadError: (() -> Unit)? = null,
) {
    val file = tryReadCoilCacheFile(url)
    if (file != null && file.exists()) {
        this.scaleType = ImageView.ScaleType.CENTER_CROP
        load(file) {
            scale(Scale.FILL)
            if (size != null) size(size)
            listener(
                onSuccess = { req, res ->
                    onLoadSuccess?.invoke()
                },
                onError = { _, _ ->
                    // A cache file that fails to decode means a poisoned cache (e.g. a server 200 + JSON error body was once cached
                    // as image content): clear that cache entry and refetch from the source, otherwise the image fails forever and never recovers.
                    CoilUtils.evictDiskCache(url)
                    momentsNetworkLoad(
                        url, size,
                        skipDiskCacheRead = true,
                        onLoadSuccess = onLoadSuccess,
                        onLoadError = onLoadError,
                    )
                },
            )
        }
    } else {
        momentsNetworkLoad(
            url, size,
            skipDiskCacheRead = false,
            onLoadSuccess = onLoadSuccess,
            onLoadError = onLoadError,
        )
    }
}

/**
 * Network loading path of [momentsAnimLoad].
 *
 * [skipDiskCacheRead] is for poisoned-cache self-healing retries: [CoilUtils.evictDiskCache] clears asynchronously,
 * so an immediate reload may still read the old cache entry; skipping disk cache reads (while keeping writes to overwrite the bad entry)
 * ensures this load really goes back to the source.
 */
private fun LottieAnimationView.momentsNetworkLoad(
    url: String?,
    size: Size?,
    skipDiskCacheRead: Boolean,
    onLoadSuccess: (() -> Unit)?,
    onLoadError: (() -> Unit)?,
) {
    uniLoad(url, size) { builder ->
        if (skipDiskCacheRead) {
            builder.diskCachePolicy(CachePolicy.WRITE_ONLY)
        }
        imageListenerByLottie(builder, this, onLoadSuccess, onLoadError)
    }
}

private fun imageListener(
    builder: ImageRequest.Builder,
    imageview: ImageView,
    ignoreError: Boolean? = null,
    onLoadSuccess: ((Drawable) -> Unit)? = null,
    onLoadError: (() -> Unit)? = null
) = builder.listener(onStart = {
    imageview.scaleType = ImageView.ScaleType.CENTER_INSIDE
}, onSuccess = { req, res ->
    imageview.scaleType = ImageView.ScaleType.CENTER_CROP
    imageview.background = null
    onLoadSuccess?.invoke(res.drawable)
}, onError = { req, err ->
    imageview.scaleType = ImageView.ScaleType.CENTER_INSIDE
    if (ignoreError != true) {
        imageview.setImageResource(R.drawable.ic_error_placeholder)
    }
    onLoadError?.invoke()
}, onCancel = {
    imageview.scaleType = ImageView.ScaleType.CENTER_INSIDE
})

private fun imageListenerByLottie(
    builder: ImageRequest.Builder,
    lottieAnimationView: LottieAnimationView,
    onLoadSuccess: (() -> Unit)? = null,
    onLoadError: (() -> Unit)? = null,
) = builder.listener(onStart = {
    lottieAnimationView.scaleType = ImageView.ScaleType.CENTER_INSIDE
    lottieAnimationView.setAnimation(LottieAssetNames.LOADING)
    lottieAnimationView.repeatCount = LottieDrawable.INFINITE
    lottieAnimationView.repeatMode = LottieDrawable.RESTART
    lottieAnimationView.playAnimation()
}, onSuccess = { req, res ->
    lottieAnimationView.cancelAnimation()
    lottieAnimationView.scaleType = ImageView.ScaleType.CENTER_CROP
    lottieAnimationView.background = null
    builder.scale(Scale.FILL)
    onLoadSuccess?.invoke()
}, onError = { req, err ->
    lottieAnimationView.scaleType = ImageView.ScaleType.CENTER_INSIDE
    builder.scale(Scale.FILL)
    lottieAnimationView.cancelAnimation()
    lottieAnimationView.setImageResource(R.drawable.ic_error_placeholder)
    onLoadError?.invoke()
}, onCancel = {
    lottieAnimationView.scaleType = ImageView.ScaleType.CENTER_INSIDE
    builder.scale(Scale.FILL)
    onLoadError?.invoke()
    lottieAnimationView.cancelAnimation()
})

fun TextView.drawableStart(@DrawableRes drawable: Int) {
    setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, 0, 0, 0)
}

fun TextView.drawableTop(@DrawableRes drawable: Int) {
    setCompoundDrawablesRelativeWithIntrinsicBounds(0, drawable, 0, 0)
}

fun TextView.drawableEnd(@DrawableRes drawable: Int) {
    setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, drawable, 0)
}

fun TextView.drawableStatEnd(@DrawableRes start: Int, @DrawableRes end: Int) {
    setCompoundDrawablesRelativeWithIntrinsicBounds(start, 0, end, 0)
}

fun EditText.nameFilters() {
    val nameFilters = arrayOf(InputFilter { source, start, end, dest, dstart, dend ->
        val result = source?.replace(Regex("\n"), "")
        result ?: ""
    }, GraphemeLengthFilter(32))
    filters = nameFilters
}

fun View.badgeContact(count: Int?) {
    badgeContactPosition(count)
    val listener = object : OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            badgeContactPosition(count)
            viewTreeObserver.removeOnGlobalLayoutListener(this)
        }
    }
    viewTreeObserver.addOnGlobalLayoutListener(listener)
}

@OptIn(ExperimentalBadgeUtils::class)
private fun View.badgeContactPosition(count: Int?) {
    this@badgeContactPosition.overlay.clear()
    if (count == 0) {
        return
    }
    BadgeDrawable.create(context).apply {
        badgeGravity = BadgeDrawable.TOP_START
        if (count != null) {
            number = count
            horizontalOffset = 56.dp2px()
            verticalOffset = 10.dp2px()
        } else {
            horizontalOffset = 54.dp2px()
            verticalOffset = 9.dp2px()
        }
        backgroundColor = resources.getColor(R.color.error_color)
        isVisible = true
        badgeTextColor = resources.getColor(R.color.white_1)
        setBounds(0, 0, 18.dp2px(), 18.dp2px())
        BadgeUtils.attachBadgeDrawable(this, this@badgeContactPosition)
    }
}

fun TextView.dealBadgeCount(count: Int) {
    if (count > 999) {
        this.text = "999+"
    } else {
        this.text = "$count"
    }
}

fun TextView.dealSwitchAccount(
    context: Context, isCurrent: Boolean, isShowClear: Boolean, @DrawableRes bgID: Int
) {
    if (isCurrent) {
        this.text = getStr(io.mosavi.android.base.R.string.multi_account_logged_in)
        this.setTextColor(ContextCompat.getColor(context, R.color.brand_7))
        this.typeface = Typeface.defaultFromStyle(Typeface.NORMAL)
        this.setBackgroundResource(0)
    } else {
        if (isShowClear) {
            this.text =
                getStr(io.mosavi.android.base.R.string.multi_account_edit_accounts_clear_popup_button)
            this.setTextColor(ContextCompat.getColor(context, R.color.white_1))
            this.typeface = Typeface.defaultFromStyle(Typeface.BOLD)
            this.setBackgroundResource(bgID)
            this.visibility = View.VISIBLE
        } else {
            this.visibility = View.INVISIBLE
        }
    }
}

private val viewClickTimes = ConcurrentHashMap<Int, Long>()
fun View.setOnSingleClickListener(interval: Long = 500L, onClick: (View) -> Unit) {
    setOnClickListener {
        // If the queue is full, remove the oldest element
        if (viewClickTimes.size >= 10) {
            viewClickTimes.remove(viewClickTimes.keys.first())  // Remove the oldest element
        }
        val currentTime = System.currentTimeMillis()
        // Get this View's last click time
        val lastClickTime = viewClickTimes[this.hashCode()] ?: 0L
        if (currentTime - lastClickTime > interval) {
            viewClickTimes[this.hashCode()] = currentTime // Update the click time
            onClick(it)
        }
    }
}


fun TextView.setSpannableColor(
    fullText: String, targetText: String, color: Int
) {
    val spannable = SpannableString(fullText)
    val start = fullText.indexOf(targetText)
    if (start != -1) {
        spannable.setSpan(
            ForegroundColorSpan(color),
            start,
            start + targetText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    this.text = spannable
}

fun TextView.setSizeAndBoldSpan(
    fullText: String, bigText: String, bigTextSizeSp: Int, smallTextSizeSp: Int
) {
    val spannable = SpannableString(fullText)

    val bigStart = fullText.indexOf(bigText)
    if (bigStart != -1) {
        // Set the large font size
        spannable.setSpan(
            AbsoluteSizeSpan(bigTextSizeSp, true),
            bigStart,
            bigStart + bigText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        // Make the large font bold
        spannable.setSpan(
            StyleSpan(Typeface.BOLD),
            bigStart,
            bigStart + bigText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    // Apply the small font size to the whole TextView (except the specific bigText)
    spannable.setSpan(
        AbsoluteSizeSpan(smallTextSizeSp, true),
        bigStart + bigText.length - 1,
        spannable.length,
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    )

    this.text = spannable
}

fun TextView.setReplyWithMore(
    replyContent: CharSequence,
    authorName: String,
    replyToName: String?,
    isWithMore: Boolean,
    moreText: String,
    onNormalClick: () -> Unit,
    onMoreClick: () -> Unit,
    onAuthorClick: () -> Unit,
    onReplyClick: (() -> Unit)
) {
    val authorNameStartIndex = 0
    var authorNameEndIndex = authorName.length
    var replyNameStartIndex = 0
    var replyNameEndIndex = 0
    if (replyToName.isNullOrEmpty()) {
        authorNameEndIndex = if (authorName.isNotBlank()) {
            authorName.length
        } else {
            0
        }
    } else {
        replyNameStartIndex =
            "${authorName}${getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb)}".length
        replyNameEndIndex = replyNameStartIndex + replyToName.length
    }
    val finalText = SpannableString(replyContent)
    if (authorName.isNotBlank()) {
        // Author click
        val authorClickable = object : ClickableSpan() {
            override fun onClick(widget: View) {
                onAuthorClick()
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.color =
                    ContextCompat.getColor(context, R.color.text_color_moments)
                ds.isUnderlineText = false
            }
        }
        finalText.setSpan(
            authorClickable,
            authorNameStartIndex,
            authorNameEndIndex,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    if (!replyToName.isNullOrBlank()) {
        // Reply target click
        val replyClickable = object : ClickableSpan() {
            override fun onClick(widget: View) {
                onReplyClick()
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.color =
                    ContextCompat.getColor(context, R.color.text_color_moments)
                ds.isUnderlineText = false
            }
        }
        finalText.setSpan(
            replyClickable,
            replyNameStartIndex,
            replyNameEndIndex,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

    if (isWithMore && moreText.isNotBlank()) {
        // Reply text click
        val normalClickable = object : ClickableSpan() {
            override fun onClick(widget: View) {
                onNormalClick()
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.color =
                    ContextCompat.getColor(context, R.color.text_color_secondary)
                ds.isUnderlineText = false
            }
        }
        finalText.setSpan(
            normalClickable,
            if (replyNameStartIndex == 0) authorNameEndIndex else replyNameEndIndex,
            finalText.length - moreText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        finalText.setSpan(
            object : ClickableSpan() {
                override fun onClick(widget: View) {
                    onMoreClick()
                }

                override fun updateDrawState(ds: TextPaint) {
                    ds.color =
                        ContextCompat.getColor(
                            context,
                            R.color.text_color_moments
                        )
                    ds.isUnderlineText = false
                }
            },
            finalText.length - moreText.length,
            finalText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    } else {
        // Reply text click
        val normalClickable = object : ClickableSpan() {
            override fun onClick(widget: View) {
                onNormalClick()
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.color =
                    ContextCompat.getColor(context, R.color.text_color_secondary)
                ds.isUnderlineText = false
            }
        }
        finalText.setSpan(
            normalClickable,
            if (replyNameStartIndex == 0) authorNameEndIndex else replyNameEndIndex,
            finalText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    movementMethod = NoLongPressLinkMovementMethod()
    highlightColor = Color.TRANSPARENT
    text = finalText
}

fun TextView.setDetailsReply(
    replyContent: CharSequence,
    replyToName: String?,
    onNormalClick: () -> Unit,
    onReplyClick: (() -> Unit)
) {
    post {
        var replyRealName = replyToName
        var replyNameStartIndex = 0
        var replyNameEndIndex = 0
        val content = if (replyRealName.isNullOrEmpty()) {
            replyContent
        } else {
            replyRealName = TextUtils.getMomentsName(replyToName)
            replyNameStartIndex =
                getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb).length
            replyNameEndIndex =
                "${getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb)}${replyRealName}".length
            getStr(
                io.mosavi.android.base.R.string.universal_label_value_format,
                "${getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb)}${replyRealName}",
                replyContent
            )
        }
        val finalText = SpannableString(content)
        if (!replyRealName.isNullOrEmpty()) {
            // Reply target click
            val replyClickable = object : ClickableSpan() {
                override fun onClick(widget: View) {
                    onReplyClick()
                }

                override fun updateDrawState(ds: TextPaint) {
                    super.updateDrawState(ds)
                    ds.color =
                        ContextCompat.getColor(context, R.color.text_color_moments)
                    ds.isUnderlineText = false
                }
            }
            finalText.setSpan(
                replyClickable,
                replyNameStartIndex,
                replyNameEndIndex,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        // Reply target click
        val normalClickable = object : ClickableSpan() {
            override fun onClick(widget: View) {
                onNormalClick()
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.color =
                    ContextCompat.getColor(context, R.color.text_color_secondary)
                ds.isUnderlineText = false
            }
        }
        finalText.setSpan(
            normalClickable,
            replyNameEndIndex,
            content.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        movementMethod = NoLongPressLinkMovementMethod()
        highlightColor = Color.TRANSPARENT
        text = finalText
    }
}

fun TextView.setInteractiveContent(
    replyContent: CharSequence,
    authorName: String,
    replyToName: String?
) {
    var replyNameStartIndex = 0
    var replyNameEndIndex = 0
    if (!replyToName.isNullOrEmpty()) {
        replyNameStartIndex =
            "${authorName}${getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb)}".length
        replyNameEndIndex = replyNameStartIndex + replyToName.length
    }
    val finalText = SpannableString(replyContent)
    if (!replyToName.isNullOrBlank()) {
        // Reply target click
        val replyClickable = object : ClickableSpan() {
            override fun onClick(widget: View) {
            }

            override fun updateDrawState(ds: TextPaint) {
                super.updateDrawState(ds)
                ds.color =
                    ContextCompat.getColor(context, R.color.text_color_moments)
                ds.isUnderlineText = false
            }
        }
        finalText.setSpan(
            replyClickable,
            replyNameStartIndex,
            replyNameEndIndex,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }
    text = finalText
}


class GraphemeLengthFilter(private val maxLength: Int) : InputFilter {

    override fun filter(
        source: CharSequence?,
        start: Int,
        end: Int,
        dest: Spanned?,
        dstart: Int,
        dend: Int
    ): CharSequence? {
        if (source == null || dest == null) return null

        val newText = buildString {
            append(dest.subSequence(0, dstart))
            append(source.subSequence(start, end))
            append(dest.subSequence(dend, dest.length))
        }

        val iterator = BreakIterator.getCharacterInstance(Locale.getDefault())
        iterator.setText(newText)

        var count = 0
        var limitIndex = 0
        var index = iterator.first()
        while (index != BreakIterator.DONE) {
            if (count == maxLength) {
                limitIndex = index
                break
            }
            index = iterator.next()
            count++
        }

        if (limitIndex == 0) return null

        val allowedText = newText.take(limitIndex)

        val keep = allowedText.length - dstart
        if (keep <= 0) return ""

        val keepEnd = start + keep
        if (keepEnd <= start) return ""

        return source.subSequence(start, keepEnd.coerceAtMost(end))
    }
}
