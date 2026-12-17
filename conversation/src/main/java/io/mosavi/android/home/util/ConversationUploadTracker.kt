package io.mosavi.android.home.util

import io.mosavi.android.media_preview.uploader.FileUploadManager
import io.mosavi.android.sdk.MossSDK
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-level tracking: chat message tempId <-> file upload task uploadId.
 *
 * Scenario: when the user taps "Recall" on an image/video/file message **still uploading**, the upload must be stopped to avoid pointless network and data usage.
 * But the `UploadTask.uploadId` returned by `file.upload(...)` and the message tempId are two independent UUIDs
 * with no persisted link, so a minimal bidirectional index is kept in memory.
 *
 * Lifecycle and consistency:
 * - Upload callbacks run on the IO thread and cancel runs on the main thread; [ConcurrentHashMap] is enough to keep put/remove atomic.
 * - When the process is killed the upload FGS dies too, so clearing the map naturally matches the upload stopping; no persistence needed.
 * - All three final states (success/failure/cancelled) must remove the entry from the map; observeStatus **does not consume Cancelled**,
 *   so on the cancel path [cancelByTempId] removes the entry itself.
 */
object ConversationUploadTracker {

    private val map = ConcurrentHashMap<String, String>()

    /** Registered when the upload starts. tempId is the message row id, uploadId is UploadTask.uploadId. */
    fun track(tempId: String, uploadId: String) {
        map[tempId] = uploadId
    }

    /** Called when the upload reaches a final state (success / failure) so the map doesn't accumulate stale entries. */
    fun untrack(tempId: String) {
        map.remove(tempId)
    }

    /**
     * Cancels the in-progress upload for the given tempId.
     *
     * @return true if a matching upload was found and cancel was triggered; false if the tempId has no in-flight upload
     *         (already uploaded / never uploaded / already cancelled).
     */
    fun cancelByTempId(tempId: String): Boolean {
        val uploadId = map.remove(tempId) ?: return false
        FileUploadManager.getInstance(MossSDK.getContext()).cancelUpload(uploadId)
        return true
    }
}
