package io.mosavi.android.media_preview.model

import com.flyjingfish.openimagelib.beans.OpenImageUrl
import com.flyjingfish.openimagelib.enums.MediaType
import io.mosavi.android.base.util.MossMediaRef
import io.mosavi.android.base.util.MossMediaResolver
import io.mosavi.android.service_interface.conversation.ForwardMessageParam


class PreviewBean : OpenImageUrl {

    var type: Int = 0

    var msgId: String? = null

    /** Conversation id; non-null only for the chat entry, used by the grid gallery page and preview paging to locate the conversation */
    var roomId: String? = null

    /** Message creation time (seconds, same unit as ConversationItemDto.createdAt); 0 for non-chat entries */
    var createdAt: Long = 0

    /** Video duration (milliseconds); null for images or when missing */
    var durationMs: Long? = null

    companion object {
        const val NONE = 0
        const val IMAGE = 1
        const val VIDEO = 2
    }

    /** Original media descriptor: original image / original video file */
    var imgRef: MossMediaRef? = null

    /** Original media descriptor: thumbnail / cover */
    var coverRef: MossMediaRef? = null

    /** Original media descriptor: original video file (for the VIDEO type) */
    var videoRef: MossMediaRef? = null

    /** Encryption key (Base64). Always taken from ref, used by the loading layer to attach the X-MOSS-FILE-KEY header. */
    val fileKey: String?
        get() = imgRef?.fileKey ?: videoRef?.fileKey ?: coverRef?.fileKey

    /** Non-null only when coming from a forwardable chat message preview; null for other entries */
    var forwardContext: ForwardMessageParam? = null

    // openimagelib reads these urls back many times (including on the main thread); cache the resolved results to avoid getLocalPath disk IO each time.
    // ref is fixed after construction and never changes, so lazy is safe.
    private val resolvedImageUrl: String by lazy {
        imgRef?.let { MossMediaResolver.resolve(it).data }.orEmpty()
    }
    private val resolvedVideoUrl: String by lazy {
        videoRef?.let { MossMediaResolver.resolve(it).data }.orEmpty()
    }
    private val resolvedCoverUrl: String by lazy {
        coverRef?.let { MossMediaResolver.resolve(it).data }.orEmpty()
    }

    override fun getImageUrl(): String = resolvedImageUrl

    override fun getVideoUrl(): String = resolvedVideoUrl

    override fun getCoverImageUrl(): String = resolvedCoverUrl

    override fun getType(): MediaType {
        return when (type) {
            IMAGE -> {
                MediaType.IMAGE
            }

            VIDEO -> {
                MediaType.VIDEO
            }

            else -> {
                MediaType.NONE
            }
        }
    }
}
