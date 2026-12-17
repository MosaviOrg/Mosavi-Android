package io.mosavi.android.moments.util

import android.content.res.Resources
import android.text.Layout
import android.text.StaticLayout
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.BindingAdapter
import com.drake.spannable.replaceSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.data.Constant.keyboardHeight
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.CreateMomentsMedia
import io.mosavi.android.base.model.WsCategory
import io.mosavi.android.base.model.WsMomentsType
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.MossMediaRef
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.data.Constant.SQUARE_MAX_COMMENTS
import io.mosavi.android.moments.model.MomentsContentData
import io.mosavi.android.moments.model.MomentsDivider
import io.mosavi.android.moments.model.MomentsImageData
import io.mosavi.android.moments.model.MomentsInteractionsData
import io.mosavi.android.moments.model.MomentsLikesData
import io.mosavi.android.moments.model.MomentsMoreComment
import io.mosavi.android.moments.model.MomentsMultipleImagesData
import io.mosavi.android.moments.model.MomentsOptionData
import io.mosavi.android.moments.model.MomentsPostData
import io.mosavi.android.moments.model.MomentsPostStateData
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.model.MomentsVideoData
import io.mosavi.android.moments.model.MomentsWsData
import io.mosavi.android.moments.model.WsMomentsLike
import io.mosavi.android.moments.model.WsMomentsPost
import io.mosavi.android.moments.model.WsMomentsReply
import io.mosavi.android.moments.ui.moments.fragment.DeleteMomentsReplyFragment
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.schema.MomentsInteraction
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MomentsInteractions
import io.mosavi.android.sdk.nostr.model.MomentsMediaType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.MomentsInteractionRepo
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.MoshiUtil
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.toolkit.web.util.ChromeUtils
import com.luck.picture.lib.entity.LocalMedia
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.lang.ref.WeakReference

object MomentsUtils {

    fun toImagePreview(data: List<Any?>?): List<PreviewBean> {
        val res = mutableListOf<PreviewBean>()
        data?.forEach {
            val b = PreviewBean()
            when (it) {
                is MomentsImageData -> {
                    b.type = PreviewBean.IMAGE
                    // url was already turned into the final address by convertImageData, so it loads as-is
                    b.imgRef = MossMediaRef(it.url, null, false)
                    b.coverRef = MossMediaRef(it.thumbnail, null, false)
                    res.add(b)
                }

                is MomentsVideoData -> {
                    b.type = PreviewBean.VIDEO
                    b.videoRef = MossMediaRef(it.url, null, false)
                    b.coverRef = MossMediaRef(it.cover ?: it.thumbnail, null, false)
                    res.add(b)
                }

                else -> {
                    b.type = PreviewBean.NONE
                    res.add(b)
                }
            }
        }
        return res
    }


    fun createMomentsReq(
        postId: String,
        kind: Int,
        replyContent: String? = null,
        replyId: String? = null,
        replyPubkey: String? = null,
    ): CreateMomentsReq? {
        val user = UserManager.getCurrentUserProfile()
        if (user == null) return null
        val keys = Keys(user.pubkey, user.secretKey)
        val req = CreateMomentsReq(
            Event.createMomentsInteractionsEvent(
                postId,
                kind,
                if (replyContent.isNullOrEmpty()) null else MomentsInteractions(replyContent),
                replyId,
                replyPubkey,
                keys
            )
        )
        return req
    }


    fun convertInteractionsData(data: MomentsInteractionsData): ArrayList<Any> {
        val result = ArrayList<Any>()
        if (data.content.isNotEmpty()) { //Comment
            var authorName = ""
            var authorAvatar = ""
            if (data.authorPubkey.isNotEmpty()) {
                val authorContactInfo =
                    ContactRepo.instance.getUserMetadataWithContact(data.authorPubkey)
                authorName = if (authorContactInfo?.getRealName()
                        ?.isNotEmpty() == true
                ) authorContactInfo.getRealName() else EncodingUtils.pubkeyShortKey(
                    data.replyToPubkey
                )
                authorAvatar = authorContactInfo?.picture ?: ""
            }
            var replyToName: String? = null
            var replyToAvatar: String? = null
            if (!data.replyToPubkey.isNullOrEmpty()) {
                val replyContactInfo =
                    ContactRepo.instance.getUserMetadataWithContact(data.replyToPubkey)
                replyToName = if (replyContactInfo?.getRealName()
                        ?.isNotEmpty() == true
                ) replyContactInfo.getRealName() else EncodingUtils.pubkeyShortKey(
                    data.replyToPubkey
                )
                replyToAvatar = replyContactInfo?.picture ?: ""
            }
            result.add(
                MomentsRealReplyData(
                    data.replyId ?: "",
                    data.authorPubkey,
                    authorName,
                    authorAvatar,
                    data.content,
                    data.replyToPubkey,
                    replyToName,
                    replyToAvatar,
                    data.publishedAt,
                    isHasLikes = false,
                    isFirst = false,
                    isLast = true
                ).apply {
                    postId = data.postId
                })
        } else {
            var authorName = ""
            var authorAvatar = ""
            if (data.authorPubkey.isNotEmpty()) {
                val authorContactInfo =
                    ContactRepo.instance.getUserMetadataWithContact(data.authorPubkey)
                authorName = if (authorContactInfo?.getRealName()
                        ?.isNotEmpty() == true
                ) authorContactInfo.getRealName() else EncodingUtils.pubkeyShortKey(
                    data.replyToPubkey
                )
                authorAvatar = authorContactInfo?.picture ?: ""
            }
            result.add(
                MomentsRealLikeData(
                    data.likeId ?: "",
                    data.authorPubkey,
                    authorName,
                    authorAvatar,
                    data.publishedAt,
                ).apply {
                    postId = data.postId
                })
        }
        return result
    }

    fun convertCreateMomentsMedia(i: LocalMedia): CreateMomentsMedia {
        val size = FileSaver.getLocalMediaSize(i)
        val type = if (i.mimeType?.startsWith("video") == true) {
            MomentsMediaType.VIDEO.type
        } else {
            MomentsMediaType.IMAGE.type
        }
        return CreateMomentsMedia(
            FileSaver.getLocalMediaPath(i), type, size.first, size.second, i.duration, i.path, null
        )
    }

    fun scrollItemBottomAboveKeyboard(
        recyclerView: RecyclerView, itemView: View, imeHeight: Int, isTopTranslate: Boolean
    ) {
        val itemTopInRecycler = itemView.top
        val itemHeight = itemView.height
        // Top coordinate of the RecyclerView on screen
        val rvLocation = IntArray(2)
        recyclerView.getLocationOnScreen(rvLocation)
        val rvTopOnScreen = rvLocation[1]
        // Actual on-screen position of the item bottom
        val itemBottomOnScreen = rvTopOnScreen + itemTopInRecycler + itemHeight
        val screenHeight = recyclerView.resources.displayMetrics.heightPixels
        val keyboardTop = screenHeight - imeHeight
        val dy = itemBottomOnScreen - keyboardTop
        if (isTopTranslate) {
            if (dy == 0) return
        } else {
            if (dy <= 0) return
        }
        // How much further it can scroll down (remaining space to the list bottom)
        val remaining =
            recyclerView.computeVerticalScrollRange() - recyclerView.computeVerticalScrollExtent() - recyclerView.computeVerticalScrollOffset()
        if (dy > remaining) {
            // Not enough to scroll -> temporarily add bottom space
            ensureBottomPadding(recyclerView, dy - remaining)
        }
        recyclerView.smoothScrollBy(0, dy)
    }

    // Put this in the class
    private var originalRvPaddingBottom = -1
    private fun ensureBottomPadding(recyclerView: RecyclerView, extraNeed: Int) {
        if (extraNeed <= 0) return
        if (originalRvPaddingBottom == -1) originalRvPaddingBottom = recyclerView.paddingBottom
        val target = originalRvPaddingBottom + extraNeed
        if (recyclerView.paddingBottom < target) {
            recyclerView.clipToPadding = false // Key: lets content scroll into the padding
            recyclerView.setPadding(
                recyclerView.paddingLeft, recyclerView.paddingTop, recyclerView.paddingRight, target
            )
        }
    }

    fun resetBottomPadding(recyclerView: RecyclerView) {
        if (originalRvPaddingBottom >= 0) {
            recyclerView.setPadding(
                recyclerView.paddingLeft,
                recyclerView.paddingTop,
                recyclerView.paddingRight,
                originalRvPaddingBottom
            )
            originalRvPaddingBottom = -1
        }
    }

    fun replyClick(
        user: User, m: MomentsRealReplyData, activity: AppCompatActivity, showComment: (() -> Unit)
    ) {
        if (user.pubkey == m.authorPubkey) { //Your own comment
            val fragment =
                DeleteMomentsReplyFragment.newInstance(m.postId ?: "", m.authorPubkey, m.replyId)
            fragment.show(
                activity.supportFragmentManager, DeleteMomentsReplyFragment.TAG
            )
        } else { //Reply to someone else's comment
            showComment()
        }
    }

    fun addKeyboardListener(
        root: View,
        onStart: () -> Unit,
        onProgress: (progress: Float) -> Unit,
        onEnd: (bottom: Int) -> Unit,
    ) {
        var lastImeHeight = 0
        ViewCompat.setWindowInsetsAnimationCallback(
            root, object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                override fun onStart(
                    animation: WindowInsetsAnimationCompat,
                    bounds: WindowInsetsAnimationCompat.BoundsCompat
                ): WindowInsetsAnimationCompat.BoundsCompat {
                    onStart()
                    return bounds
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>
                ): WindowInsetsCompat {
                    // Find the running IME animation
                    val imeAnimation = runningAnimations.find {
                        it.typeMask and WindowInsetsCompat.Type.ime() != 0
                    }
                    if (imeAnimation != null && keyboardHeight > 0) {
                        // Get the animation progress fraction
                        val fraction = imeAnimation.interpolatedFraction
                        val offsetY = if (lastImeHeight > 0) {
                            (1 - fraction) * keyboardHeight
                        } else {
                            fraction * keyboardHeight
                        }
                        onProgress(-offsetY)
                    } else {
                        val bottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        val imeBottom = if (keyboardHeight == 0) {
                            bottom
                        } else {
                            if (bottom <= keyboardHeight) {
                                bottom
                            } else {
                                keyboardHeight
                            }
                        }
                        onProgress(-imeBottom.toFloat())
                    }
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    super.onEnd(animation)
                    val imeBottom = ViewCompat.getRootWindowInsets(root)
                        ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                    if (imeBottom > 0) {
                        val bottom = if (imeBottom <= keyboardHeight) {
                            imeBottom
                        } else {
                            keyboardHeight
                        }
                        lastImeHeight = bottom
                        onEnd(bottom)
                    } else {
                        lastImeHeight = 0
                        onEnd(0)
                    }
                }
            })
    }

    fun parseMomentsWs(message: String, fromApp: Boolean = false): MomentsWsData {
        val data = MomentsWsData()
        val root = JSONObject(message)
        val categoryKey = "category"
        if (root.has(categoryKey)) {
            when (root.getString(categoryKey)) {
                WsCategory.MOMENTS.type -> {
                    val secKey = root.optString("encrypt_key")
                    val dataJson = if (secKey.isNotEmpty()) {
                        val rootData = root.getString("data")
                        val priKey = MossSDK.keys?.privkey ?: return data
                        if (MossSDK.getBotKey().isEmpty()) return data
                        val decryptKey =
                            Nip44v2.decryptByteArray(secKey, priKey, MossSDK.getBotKey()) { msg ->
                                L.e("decrypt ws key failed: $msg")
                            }
                        if (decryptKey == null) return data
                        val decryptData =
                            EncryptUtils.aesDecrypt(decryptKey, rootData) { msg ->
                                L.e("decrypt ws data failed: $msg")
                            } ?: return data
                        L.d { "CallSocket $decryptData" }
                        JSONObject(decryptData)
                    } else {
                        root.getJSONObject("data")
                    }
                    val feedKey = "squareFeed"
                    if (dataJson.has(feedKey)) {
                        val items = dataJson.getJSONArray(feedKey)
                        if (items != null) {
                            for (i in 0 until items.length()) {
                                val item = items.getJSONObject(i)
                                when (item.getString("type")) {
                                    WsMomentsType.POST.type -> {
                                        val post = item.toString().fromJson<WsMomentsPost>()
                                        post?.post?.postId = post.postId
                                        if (post?.post?.deletedAt == null && post?.post?.authorPubkey != UserManager.getCurrentUserProfile()?.pubkey) {
                                            Constant.unread.newPostPubkey = post?.post?.authorPubkey
                                        }
                                        post?.post?.let {
                                            it.postId = post.postId
                                            data.posts.add(it)
                                        }
                                    }

                                    WsMomentsType.LIKE.type -> {
                                        val like = item.toString().fromJson<WsMomentsLike>()
                                        if (like?.like?.isSelfInvolved == true && like.like.authorPubkey != UserManager.getCurrentUserProfile()?.pubkey) {
                                            MomentsInteractionRepo.instance.createOrUpdate(
                                                MomentsInteraction().apply {
                                                    id = like.like.likeId
                                                    authorPubkey = like.like.authorPubkey
                                                    postId = like.postId
                                                    type = WsMomentsType.LIKE.type
                                                    post = like.post.toJson()
                                                    likes = like.like.toJson()
                                                    insertedAt = like.like.publishedAt
                                                        ?: System.currentTimeMillis()
                                                    deletedAt = like.like.deletedAt
                                                })
                                        }
                                        like?.like?.let {
                                            it.postId = like.postId
                                            ContactRepo.instance.getUserMetadataWithContact(it.authorPubkey)
                                                ?.let { c ->
                                                    it.authorName = c.getShowName()
                                                    it.authorAvatar = c.picture ?: ""
                                                }
                                            data.likes.add(it)
                                        }
                                    }

                                    WsMomentsType.REPLY.type -> {
                                        val reply = item.toString().fromJson<WsMomentsReply>()
                                        if (reply?.reply?.isSelfInvolved == true && reply.reply.authorPubkey != UserManager.getCurrentUserProfile()?.pubkey) {
                                            MomentsInteractionRepo.instance.createOrUpdate(
                                                MomentsInteraction().apply {
                                                    id = reply.reply.replyId
                                                    authorPubkey = reply.reply.authorPubkey
                                                    postId = reply.postId
                                                    type = WsMomentsType.REPLY.type
                                                    post = reply.post.toJson()
                                                    this.reply = reply.reply.toJson()
                                                    insertedAt = reply.reply.publishedAt
                                                        ?: System.currentTimeMillis()
                                                    deletedAt = reply.reply.deletedAt
                                                })
                                        }
                                        reply?.reply?.let {
                                            it.postId = reply.postId
                                            ContactRepo.instance.getUserMetadataWithContact(it.authorPubkey)
                                                ?.let { c ->
                                                    it.authorName = c.getShowName()
                                                    it.authorAvatar = c.picture ?: ""
                                                }
                                            ContactRepo.instance.getUserMetadataWithContact(it.replyToPubkey)
                                                ?.let { c ->
                                                    it.replyToName = c.getShowName()
                                                    it.replyToAvatar = c.picture ?: ""
                                                }
                                            data.replies.add(it)
                                        }
                                    }
                                }
                            }
                            if (fromApp) {
                                notifyUnreadHint()
                            }
                        }
                    }
                }
            }
        }
        return data
    }


    fun notifyUnreadHint() {
        CoroutineScope(Dispatchers.IO).launch {
            val items = DBHelper.inQueueQuery {
                MomentsInteractionRepo.instance.queryAllUnreadNew(
                    InteractiveCacheManager.getReadTime()
                )
            }
            Constant.unread.unread = items?.size ?: 0
            Constant.unread.pubkey = items?.firstOrNull()?.authorPubkey
            CoroutineEventBus.tryPostSticky(Constant.unread)
        }
    }

    fun getRichMessage(
        weakActivity: WeakReference<AppCompatActivity>, content: String
    ): CharSequence {
        var result: CharSequence = content
        result = result.replaceSpan(RegexUtil.url.toRegex()) {
            val url = it.value
            HighlightSpan(weakActivity.get()?.getColor(R.color.text_color_moments)) { view ->
                // Prevent a link tap from also opening the post details, especially for channel links that need async handling.
                view.cancelPendingInputEvents()
                weakActivity.get()?.let { a ->
                    ChromeUtils.tryOpenShareUrl(a, url)
                }
            }
        }
        return result
    }

    fun isInSquareCacheDuration(t1: Long, t2: Long): Boolean {
        val diff = kotlin.math.abs(t1 - t2)
        return diff <= Constant.SQUARE_PAGE_CACHE_DURATION * 1000
    }


    private var sampleTextViewRef: WeakReference<AppCompatTextView>? = null
    fun getRealReplyContent(
        realReplyData: MomentsRealReplyData,
        moreText: String? = null,
    ): MomentsRealReplyData {
        if (moreText == null) { //No max line limit needed
            return realReplyData
        } else {
            val fullText = if (realReplyData.replyToName.isNullOrEmpty()) {
                if (realReplyData.authorName?.isBlank() == true) {
                    realReplyData.content
                } else {
                    getStr(
                        io.mosavi.android.base.R.string.universal_label_value_format,
                        "${realReplyData.authorName}",
                        realReplyData.content
                    )
                }
            } else {
                getStr(
                    io.mosavi.android.base.R.string.universal_label_value_format,
                    "${realReplyData.authorName}${getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb)}${realReplyData.replyToName}",
                    realReplyData.content
                )
            }
            realReplyData.realContent = fullText
            return try {
                MossSDK.getCurrentActivity()?.let { activity ->
                    var textView = sampleTextViewRef?.get()
                    if (textView == null) {
                        textView = AppCompatTextView(activity)
                        textView.textSize = 15f
                        textView.setPadding(8.dp2px(), 0, 8.dp2px(), 0)
                        sampleTextViewRef = WeakReference(textView)
                    }
                    val displayMetrics = Resources.getSystem().displayMetrics
                    val maxWidth = displayMetrics.widthPixels - 100.dp2px() // Screen width (px)
                    val textPaint = textView.paint
                    val layout = StaticLayout.Builder.obtain(
                        fullText, 0, fullText.length, textPaint, maxWidth
                    ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(
                        textView.lineSpacingExtra, textView.lineSpacingMultiplier
                    ).setIncludePad(true).build()
                    if (layout.lineCount > Constant.SQUARE_MAX_REPLY_LINES) {
                        val lastLine = Constant.SQUARE_MAX_REPLY_LINES - 1
                        val lastLineStart = layout.getLineStart(lastLine)
                        val lastLineEnd = layout.getLineEnd(lastLine)
                        // Full content of the last line
                        val lastLineText =
                            fullText.subSequence(lastLineStart, lastLineEnd).toString()
                        val lastLineWidth = layout.getLineWidth(lastLine)
                        val moreWidth = textPaint.measureText("...$moreText")
                        if (moreWidth + lastLineWidth > maxWidth) {
                            // Reserve the width of "...more" in the last line and see how many characters still fit
                            val cutCount = textPaint.breakText(
                                lastLineText,
                                0,
                                lastLineText.length,
                                true,
                                (lastLineWidth - moreWidth).coerceAtLeast(0f),
                                null
                            )
                            realReplyData.realContent =
                                fullText.subSequence(0, lastLineStart + cutCount).toString()
                                    .trimEnd() + "...$moreText"
                        } else {
                            realReplyData.realContent =
                                fullText.subSequence(0, lastLineEnd).toString()
                                    .trimEnd() + "...$moreText"
                        }
                        realReplyData.isWithMore = true
                    } else {
                        realReplyData.realContent = fullText
                    }
                    realReplyData
                } ?: run {
                    realReplyData
                }
            } catch (_: Exception) {
                realReplyData
            }
        }
    }

    fun parseUnread(unread: Int): String {
        return if (unread > 999) {
            "999+"
        } else if (unread > 0) {
            unread.toString()
        } else {
            ""
        }
    }

    fun calcFirstSquareAnimTime(t1: Long, t2: Long): Long {
        return 800 - (t2 - t1)
    }

    fun convertSquarePostData(post: MomentsPostData): ArrayList<Any> {
        val result = ArrayList<Any>()
        try {
            val postContactInfo =
                ContactRepo.instance.getUserMetadataWithContact(post.authorPubkey)
            result.add(
                MomentsUserData(
                    post.postId,
                    postContactInfo?.pubkey ?: post.authorPubkey,
                    if (postContactInfo?.getShowName()?.isNotEmpty() == true)
                        postContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(post.authorPubkey),
                    postContactInfo?.picture,
                    post.publishedAt ?: 0
                )
            )
            if (post.content.isNotEmpty()) {
                result.add(
                    MomentsContentData(post.postId, post.content)
                )
            } else {
                result.add(MomentsDivider(post.postId, 10))
            }
            val imageList = post.mediaList?.filter { it.type == 1 }
            if (imageList?.size == 1) {
                val image =
                    MoshiUtil.fromJson<MomentsImageData>(imageList.first().content.toJson())
                image?.let {
                    val mediaRatio =
                        MediaUtil.getMomentsMediaRatio(image.width, image.height, false)
                    result.add(
                        convertImageData(
                            image,
                            mediaRatio.first,
                            mediaRatio.second,
                            post.postId
                        )
                    )
                }
            } else {
                if (!imageList.isNullOrEmpty()) {
                    val chunked = imageList.chunked(3)
                    chunked.forEach { list ->
                        val medias = ArrayList<MomentsImageData>()
                        list.forEach { item ->
                            val image =
                                MoshiUtil.fromJson<MomentsImageData>(item.content.toJson())
                            image?.let {
                                medias.add(
                                    convertImageData(
                                        image,
                                        MediaUtil.momentsImageFixedSize,
                                        MediaUtil.momentsImageFixedSize,
                                        post.postId
                                    )
                                )
                            }
                        }
                        if (medias.isNotEmpty()) {
                            result.add(MomentsMultipleImagesData(medias, post.postId))
                        }
                    }
                    result.add(MomentsDivider(post.postId, 5))
                }
            }

            val videoList = post.mediaList?.filter { it.type == 2 }
            if (!videoList.isNullOrEmpty()) {
                val video =
                    MoshiUtil.fromJson<MomentsVideoData>(videoList.first().content.toJson())
                video?.let {
                    result.add(convertVideoData(video, post.postId))
                }
            }
            val likeList = post.likeList
            if (!likeList.isNullOrEmpty()) {
                val user = UserManager.getCurrentUserProfile()
                val find = likeList.find { it.authorPubkey == user?.pubkey }
                result.add(
                    MomentsOptionData(
                        post.postId,
                        find != null,
                        post.authorPubkey,
                        find?.likeId
                    )
                )
                result.add(MomentsDivider(post.postId, 10))
                val likes = ArrayList<MomentsRealLikeData>()
                likeList.forEach { likeData ->
                    val likeContactInfo =
                        ContactRepo.instance.getUserMetadataWithContact(likeData.authorPubkey)
                    likes.add(
                        MomentsRealLikeData(
                            likeData.likeId,
                            likeData.authorPubkey,
                            likeContactInfo?.getShowName() ?: "",
                            likeContactInfo?.picture ?: "",
                            likeData.publishedAt
                        ).apply {
                            postId = post.postId
                        }
                    )
                }
                result.add(
                    MomentsLikesData(
                        post.postId, likes, (post.likesCount ?: 0),
                        !post.replyList.isNullOrEmpty()
                    )
                )
            } else {
                result.add(MomentsOptionData(post.postId, false, post.authorPubkey, null))
            }
            post.replyList?.let { replies ->
                if (replies.isNotEmpty()) {
                    if (post.likeList.isNullOrEmpty())
                        result.add(MomentsDivider(post.postId, 10))
                    replies.take(SQUARE_MAX_COMMENTS).forEachIndexed { index, reply ->
                        var authorName = ""
                        var authorAvatar = ""
                        if (reply.authorPubkey.isNotEmpty()) {
                            val authorContactInfo =
                                ContactRepo.instance.getUserMetadataWithContact(reply.authorPubkey)
                            authorName = if (authorContactInfo?.getShowName()?.isNotEmpty() == true)
                                authorContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(
                                reply.replyToPubkey
                            )
                            authorAvatar = authorContactInfo?.picture ?: ""
                        }
                        var replyToName: String? = null
                        var replyToAvatar: String? = null
                        if (!reply.replyToPubkey.isNullOrEmpty()) {
                            val replyContactInfo =
                                ContactRepo.instance.getUserMetadataWithContact(reply.replyToPubkey)
                            replyToName = if (replyContactInfo?.getShowName()?.isNotEmpty() == true)
                                replyContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(
                                reply.replyToPubkey
                            )
                            replyToAvatar = replyContactInfo?.picture ?: ""
                        }
                        val realReplyData = MomentsRealReplyData(
                            reply.replyId,
                            reply.authorPubkey,
                            TextUtils.getMomentsName(authorName), authorAvatar,
                            reply.content,
                            reply.replyToPubkey,
                            TextUtils.getMomentsName(replyToName), replyToAvatar,
                            reply.publishedAt,
                            isHasLikes = !post.likeList.isNullOrEmpty(),
                            isFirst = index == 0,
                            isLast = replies.size <= Constant.SQUARE_MAX_COMMENTS && index == replies.size - 1
                        ).apply {
                            postId = post.postId
                        }
                        result.add(
                            MomentsUtils.getRealReplyContent(
                                realReplyData,
                                getStr(io.mosavi.android.moments.R.string.moments_detail_page_title)
                            )
                        )
                    }
                    if ((post.repliesCount ?: 0) > SQUARE_MAX_COMMENTS) {
                        result.add(
                            MomentsMoreComment(
                                post.postId,
                                getStr(io.mosavi.android.moments.R.string.moments_feed_post_comment_view_more)
                            )
                        )
                    }
                }
            }
            result.add(MomentsDivider(post.postId, 18))
            return result
        } catch (e: Exception) {
            L.e(e)
            return result
        }
    }

    fun convertImageData(
        image: MomentsImageData,
        width: Int, height: Int,
        postId: String
    ): MomentsImageData {
        // Tell old from new media: old data stores a full http(s) URL; the new chunked upload stores a relative filePath (BASE_URL must be prepended).
        // Can't use whether thumbnail is empty - GIF chunked uploads don't generate a static thumbnail, so thumbnail is empty anyway,
        // which would be misjudged as old data, leaving the url without a host so the receiver can't load it.
        return if (FileProxyUtils.isRemoteHttpUrl(image.url)) { //Old version data
            val localPath = FileCacheManager.getLocalPath(image.url)
            MomentsImageData(
                localPath ?: image.url, width, height, localPath ?: image.url,
            ).apply {
                this.postId = postId
            }
        } else { //Chunked upload data; when a GIF's thumbnail is empty it falls back to showing url (the original), consistent with iOS
            MomentsImageData(
                FileProxyUtils.chunkedUrlOrEmpty(image.url), width, height,
                FileProxyUtils.chunkedUrlOrEmpty(image.thumbnail),
            ).apply {
                this.postId = postId
            }
        }
    }

    fun convertVideoData(video: MomentsVideoData, postId: String): MomentsVideoData {
        val mediaRatio = MediaUtil.getMomentsMediaRatio(video.width, video.height, true)
        // Same criterion as convertImageData: old data stores a full http(s) URL, the new chunked upload stores a relative filePath.
        return if (FileProxyUtils.isRemoteHttpUrl(video.url)) { //Old version data
            MomentsVideoData(
                video.url,
                mediaRatio.first,
                mediaRatio.second,
                video.duration,
                null, video.cover
            ).apply {
                this.postId = postId
            }
        } else { //Chunked upload version data
            MomentsVideoData(
                FileProxyUtils.chunkedUrlOrEmpty(video.url),
                mediaRatio.first,
                mediaRatio.second,
                video.duration,
                FileProxyUtils.chunkedUrlOrEmpty(video.thumbnail), null,
            ).apply {
                this.postId = postId
            }
        }
    }


    fun addReply(
        adapter: BindingAdapter,
        reply: MomentsRealReplyData,
        isSquare: Boolean,
        onResult: () -> Unit
    ) {
        try {
            val models = adapter.models
            val isHave =
                models?.filterIsInstance<MomentsRealReplyData>()
                    ?.any { it.replyId == reply.replyId }
            if (isHave == true) //The comment already exists
                return
            val moreComments = models?.any { it is MomentsMoreComment && it.postId == reply.postId }
            if (moreComments == true) //Display limit already reached
                return
            models?.filterIsInstance<MomentsRealReplyData>()?.filter { it.postId == reply.postId }
                ?.let { list ->
                    if (list.isNotEmpty()) {
                        val indexOf = models.indexOf(list.last())
                        if (isSquare && list.size >= Constant.SQUARE_MAX_COMMENTS) {
                            adapter.addModels(
                                listOf(
                                    MomentsMoreComment(
                                        reply.postId ?: "",
                                        getStr(io.mosavi.android.moments.R.string.moments_feed_post_comment_view_more)
                                    )
                                ),
                                true,
                                indexOf + 1
                            )
                        } else {
                            adapter.addModels(listOf(reply), true, indexOf + 1)
                        }
                    } else { //This post has no comments yet
                        val likes = models.filterIsInstance<MomentsLikesData>()
                            .find { it.postId == reply.postId }
                        if (likes == null) { //No likes
                            val option =
                                models.find { it is MomentsOptionData && it.postId == reply.postId }
                            if (option != null) {
                                adapter.addModels(
                                    listOf(MomentsDivider(reply.postId ?: "", 10), reply),
                                    true,
                                    models.indexOf(option) + 1
                                )
                            }
                        } else {
                            likes.isHasComments = true
                            val indexOf = models.indexOf(likes)
                            adapter.notifyItemChanged(indexOf + adapter.headerCount) //Updating via the system method needs +1 for the header
                            adapter.addModels(listOf(reply), true, indexOf + 1)
                        }
                    }
                    onResult()
                }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    fun addLike(adapter: BindingAdapter, data: MomentsRealLikeData, user: User) {
        try {
            val models = adapter.models
            val postData =
                models?.filterIsInstance<MomentsLikesData>()?.find { it.postId == data.postId }
            if (postData != null && postData.likes.any { it.likeId == data.likeId || it.authorPubkey == data.authorPubkey }) {//This like already exists
                return
            }
            val optionData =
                models?.filterIsInstance<MomentsOptionData>()?.find { it.postId == data.postId }
            if (optionData != null) { //Hasn't liked this post
                val optionIndex = models.indexOf(optionData)
                if (data.authorPubkey == user.pubkey) { //It's you, so update the like UI
                    optionData.isLiked = true
                    optionData.likeId = data.likeId
                    // A payload retains the holder so the local click animation can finish.
                    adapter.notifyItemChanged(optionIndex + adapter.headerCount, true)
                }
                val likesData =
                    models.filterIsInstance<MomentsLikesData>().find { it.postId == data.postId }
                if (likesData == null) { //Nobody has liked this post yet
                    val hasReply =
                        models.any { it is MomentsRealReplyData && it.postId == data.postId }
                    if (hasReply) { //Having comments means a divider was already added below the option
                        adapter.addModels(
                            listOf(
                                MomentsLikesData(
                                    data.postId, arrayListOf(data), 1, hasReply
                                )
                            ), true, optionIndex + 2
                        )
                    } else { //No comments means there is no divider below the option
                        adapter.addModels(
                            listOf(
                                MomentsDivider(data.postId, 10),
                                MomentsLikesData(
                                    data.postId, arrayListOf(data), 1, hasReply
                                )
                            ), true, optionIndex + 1
                        )
                    }
                } else { //Add a like to existing like info
                    likesData.likesCount = likesData.likesCount + 1
                    likesData.likes.add(data)
                    adapter.notifyItemChanged(models.indexOf(likesData) + adapter.headerCount)
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    fun deleteLike(
        adapter: BindingAdapter,
        postId: String,
        authorPubkey: String,
        likeId: String,
        user: User
    ) {
        try {
            val models = adapter._data
            val likesData =
                models?.filterIsInstance<MomentsLikesData>()?.find { it.postId == postId }
            if (likesData != null) { //Someone has liked this post
                val likes = likesData.likes
                if (likes.removeIf { it.likeId == likeId }) {
                    if (authorPubkey == user.pubkey) { //It's you, so update the like UI
                        val optionData =
                            models.filterIsInstance<MomentsOptionData>()
                                .find { it.postId == postId }
                        optionData?.likeId = ""
                        if (optionData != null && optionData.isLiked) {
                            optionData.isLiked = false
                            // A payload retains the holder so an in-flight like animation is cancelled in place instead of swapped.
                            adapter.notifyItemChanged(models.indexOf(optionData) + adapter.headerCount, false)
                        }
                    }
                    val index = models.indexOf(likesData)
                    likesData.likesCount = likesData.likesCount - 1
                    if (likes.isNotEmpty()) {
                        adapter.notifyItemChanged(index + adapter.headerCount)
                    } else {
                        models.removeAt(index)
                        adapter.notifyItemRemoved(index + adapter.headerCount)
                        val hasReplies =
                            models.filterIsInstance<MomentsRealReplyData>()
                                .any { it.postId == postId }
                        if (!hasReplies) { //Neither likes nor comments
                            val optionData =
                                models.filterIsInstance<MomentsOptionData>()
                                    .find { it.postId == postId }
                            if (optionData != null) { //To remove the previously added divider
                                val optionNextIndex = models.indexOf(optionData) + 1
                                val optionNext = models[optionNextIndex]
                                if (optionNext is MomentsDivider && optionNext.divider == 10) {
                                    models.removeAt(optionNextIndex)
                                    adapter.notifyItemRemoved(optionNextIndex + adapter.headerCount)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    fun deleteReply(
        adapter: BindingAdapter,
        postId: String,
        replyId: String
    ) {
        try {
            val models = adapter._data
            val replyData = models?.filterIsInstance<MomentsRealReplyData>()
                ?.find { it.postId == postId && it.replyId == replyId }
            if (replyData != null) {
                val index = models.indexOf(replyData)
                models.removeAt(index)
                adapter.notifyItemRemoved(index + adapter.headerCount)
                val hasReplies =
                    models.filterIsInstance<MomentsRealReplyData>().any { it.postId == postId }
                if (!hasReplies) { //No other comments on this post after deleting this one
                    val likesData =
                        models.filterIsInstance<MomentsLikesData>().find { it.postId == postId }
                    if (likesData != null) {
                        likesData.isHasComments = false
                        val index = models.indexOf(likesData)
                        adapter.notifyItemChanged(index + adapter.headerCount)
                    } else { //Neither likes nor comments
                        val optionData =
                            models.filterIsInstance<MomentsOptionData>()
                                .find { it.postId == postId }
                        if (optionData != null) { //To remove the previously added divider
                            val optionNextIndex = models.indexOf(optionData) + 1
                            val optionNext = models[optionNextIndex]
                            if (optionNext is MomentsDivider && optionNext.divider == 10) {
                                models.removeAt(optionNextIndex)
                                adapter.notifyItemRemoved(optionNextIndex + adapter.headerCount)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }


    fun getDeletePostIndexes(models: MutableList<Any?>?, postId: String): ArrayList<Int> {
        val deleteIndexes = ArrayList<Int>()
        try {
            models?.forEachIndexed { index, item ->
                when (item) {
                    is MomentsUserData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsContentData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsImageData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsVideoData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsMultipleImagesData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsOptionData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsLikesData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsRealReplyData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsMoreComment -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsDivider -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }

                    is MomentsPostStateData -> {
                        if (item.postId == postId) {
                            deleteIndexes.add(index)
                        }
                    }
                }
            }
            return deleteIndexes
        } catch (e: Exception) {
            L.e(e)
            return deleteIndexes
        }
    }

}
