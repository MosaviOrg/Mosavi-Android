package io.mosavi.android.base.manager

import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight global state of in-progress uploads.
 *
 * Written by the media-preview upload service (FileUploadService) when the active/queued task count changes,
 * and read by the business layer (e.g. the account-switch guard in settings). Only exposes "whether any upload is in progress", not task details,
 * mirroring [RelaySubscribeManager.isFetching] so feature modules don't depend on media-preview directly.
 */
object UploadStateManager {

    private val activeCount = AtomicInteger(0)

    /** Synced by the upload service when the total of active + queued tasks changes. Negative values are clamped to 0. */
    fun updateActiveCount(count: Int) {
        activeCount.set(count.coerceAtLeast(0))
    }

    /** Whether any task is currently uploading (including queued). */
    fun hasActiveUploads(): Boolean = activeCount.get() > 0
}
