package io.mosavi.android.media_preview.uploader

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import io.mosavi.android.base.manager.UploadStateManager
import io.mosavi.android.sdk.coroutines.DefaultDispatcherProvider
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeoutException

class FileUploadService : Service() {

    companion object {
        private const val ACTION_START_UPLOAD = "ACTION_START_UPLOAD"
        const val ACTION_CANCEL_UPLOAD = "ACTION_CANCEL_UPLOAD"
        private const val ACTION_CANCEL_ALL = "ACTION_CANCEL_ALL"
        private const val ACTION_SET_MAX_CONCURRENT = "ACTION_SET_MAX_CONCURRENT"

        private const val EXTRA_FILE_URI = "file_uri"
        private const val EXTRA_FILE_NAME = "file_name"
        private const val EXTRA_FILE_USE_TYPE = "file_use_type"
        private const val EXTRA_UPLOAD_ID = "upload_id"
        private const val EXTRA_MAX_CONCURRENT = "max_concurrent"
        private const val EXTRA_ENCRYPT = "encrypt"
        private const val EXTRA_THUMBNAIL_PATH = "thumbnail_path"
        private const val FOREGROUND_NOTIFICATION_ID = 6999

        fun startUpload(
            context: Context,
            uploadId: String,
            fileUri: Uri,
            fileName: String? = null,
            fileUseType: FilePurpose? = null,
            encrypt: Boolean = true,
            thumbnailFile: File? = null,
        ) {
            val intent = Intent(context, FileUploadService::class.java).apply {
                action = ACTION_START_UPLOAD
                putExtra(EXTRA_FILE_URI, fileUri)
                putExtra(EXTRA_FILE_NAME, fileName)
                putExtra(EXTRA_FILE_USE_TYPE, fileUseType)
                putExtra(EXTRA_UPLOAD_ID, uploadId)
                putExtra(EXTRA_ENCRYPT, encrypt)
                thumbnailFile?.absolutePath?.let { putExtra(EXTRA_THUMBNAIL_PATH, it) }
            }
            try {
                ContextCompat.startForegroundService(context, intent)
                L.i("Uploader FileUploadService started foreground service for upload: $uploadId")
            } catch (e: Exception) {
                L.e(e, "Uploader FileUploadService failed to start foreground service: ${e.message}")
                // The caller hasn't called observeUpload yet, and emitStatus only delivers to existing flows, so create the flow before emitting;
                // replay = 1 ensures later subscribers also receive the terminal failure state.
                // This flow is never removed, so each failed start leaves one behind; the volume is negligible
                UploadStatusObserver.observeUpload(uploadId)
                UploadStatusObserver.emitStatus(
                    UploadStatus.Completed(UploadResult.Failed(uploadId = uploadId, error = e))
                )
            }
        }

        fun cancelUpload(context: Context, uploadId: String) {
            val intent = Intent(context, FileUploadService::class.java).apply {
                action = ACTION_CANCEL_UPLOAD
                putExtra(EXTRA_UPLOAD_ID, uploadId)
            }
            try { context.startService(intent) } catch (t: Throwable) {
                L.e(t, "Failed to start service for cancel upload")
            }
        }

        fun cancelAllUploads(context: Context) {
            val intent = Intent(context, FileUploadService::class.java).apply {
                action = ACTION_CANCEL_ALL
            }
            try { context.startService(intent) } catch (t: Throwable) {
                L.e(t, "Failed to start service for cancel all")
            }
        }

        /**
         * Dynamically adjusts the maximum number of concurrent tasks in the upload queue.
         * Takes effect immediately for newly started tasks; tasks already holding a slot are unaffected.
         */
        fun setMaxConcurrentTasks(context: Context, max: Int) {
            val intent = Intent(context, FileUploadService::class.java).apply {
                action = ACTION_SET_MAX_CONCURRENT
                putExtra(EXTRA_MAX_CONCURRENT, max)
            }
            try { context.startService(intent) } catch (t: Throwable) {
                L.e(t, "Failed to start service for setMaxConcurrent")
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var fileUploader: FileUploader
    private lateinit var notificationManager: UploadNotificationManager

    /** Active upload task Jobs (running or waiting on the semaphore) */
    private val activeJobs = ConcurrentHashMap<String, Job>()
    /**
     * The startId from the most recent [onStartCommand].
     * Always used for stopSelf when stopping the service: task completion order is unrelated to startId order,
     * and using the old startId captured at enqueue time would often make stopSelf ineffective, leaving the service idling.
     * Read and written only on the main thread (onStartCommand and serviceScope are both Main).
     */
    private var lastStartId = -1

    /**
     * File-level admission gate controlling how many files can enter the prepare + producer stage.
     * Coroutines already waiting on the old gate are unaffected when it's replaced; new tasks use the new gate.
     */
    @Volatile
    private lateinit var activeFileSemaphore: Semaphore
    @Volatile
    private lateinit var chunkUploadPool: ChunkUploadPool
    private var currentMaxConcurrent = UploadConfig.DEFAULT_MAX_CONCURRENT_TASKS

    override fun onCreate() {
        super.onCreate()
        val systemNotificationManager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager = UploadNotificationManager(this, systemNotificationManager)
        // Create the pool and uploader from the same config to avoid re-reading remote config and concurrency drift
        val uploadConfig = UploadConfig.fromRemoteConfig(this)
        val maxConcurrent = uploadConfig.maxConcurrentTasks
        activeFileSemaphore = Semaphore(maxConcurrent)
        chunkUploadPool = ChunkUploadPool(maxConcurrent)
        currentMaxConcurrent = maxConcurrent
        fileUploader = FileUploader(
            context = this,
            dispatchers = DefaultDispatcherProvider,
            chunkUploadPool = chunkUploadPool,
            uploadConfig = uploadConfig,
        )
        L.i("Uploader FileUploadService onCreate() maxConcurrentTasks=$maxConcurrent")
    }

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        L.i("Uploader onStartCommand() action=${intent?.action}")
        lastStartId = startId
        when (intent?.action) {
            ACTION_START_UPLOAD -> {
                val fileUri = intent.getParcelableExtra<Uri>(EXTRA_FILE_URI)
                val fileName = intent.getStringExtra(EXTRA_FILE_NAME)
                val fileUseType = intent.getSerializableExtra(EXTRA_FILE_USE_TYPE) as? FilePurpose
                val uploadId = intent.getStringExtra(EXTRA_UPLOAD_ID)
                val encrypt = intent.getBooleanExtra(EXTRA_ENCRYPT, true)
                val thumbnailFile = intent.getStringExtra(EXTRA_THUMBNAIL_PATH)?.let { File(it) }
                if (fileUri != null && uploadId != null) {
                    val foregroundStarted = runCatching {
                        ensureServiceForeground()
                    }.onFailure { throwable ->
                        L.e(throwable, "Uploader onStartCommand() failed to enter foreground for uploadId=$uploadId")
                        // Without a terminal state the caller would stay "Uploading" forever; UploadTask holds its own flow reference, so clearing the table in onDestroy doesn't affect delivery
                        UploadStatusObserver.emitStatus(
                            UploadStatus.Completed(
                                UploadResult.Failed(uploadId = uploadId, error = throwable)
                            )
                        )
                        stopSelf(startId)
                    }.isSuccess
                    if (!foregroundStarted) {
                        return START_NOT_STICKY
                    }
                    enqueueUpload(uploadId, fileUri, fileName, fileUseType, encrypt, thumbnailFile)
                } else {
                    L.e("Uploader onStartCommand() missing upload params fileUri=$fileUri uploadId=$uploadId")
                    stopIfIdle()
                }
            }
            ACTION_CANCEL_UPLOAD -> {
                val uploadId = intent.getStringExtra(EXTRA_UPLOAD_ID)
                if (uploadId != null) {
                    cancelUpload(uploadId)
                } else {
                    stopIfIdle()
                }
            }
            ACTION_CANCEL_ALL -> cancelAllUploads()
            ACTION_SET_MAX_CONCURRENT -> {
                val max = intent.getIntExtra(EXTRA_MAX_CONCURRENT, currentMaxConcurrent)
                updateMaxConcurrent(max)
                stopIfIdle()
            }
            else -> {
                L.e("Uploader onStartCommand() unsupported action=${intent?.action}")
                stopIfIdle()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        L.i("Uploader FileUploadService onDestroy()")
        serviceScope.cancel()
        UploadStateManager.updateActiveCount(0)
        // Fallback: make sure the foreground notification is cleared when the service is destroyed, to avoid leftovers in edge-case timing.
        notificationManager.cancelNotification(FOREGROUND_NOTIFICATION_ID)
        UploadStatusObserver.clearAllUploadStreams()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        L.e("Uploader FileUploadService onTimeout() startId=$startId fgsType=$fgsType")
        activeJobs.forEach { (uploadId, job) ->
            job.cancel()
            UploadStatusObserver.emitStatus(
                UploadStatus.Completed(
                    UploadResult.Failed(
                        uploadId = uploadId,
                        error = TimeoutException("Foreground service dataSync timeout")
                    )
                )
            )
        }
        activeJobs.clear()
        syncActiveUploadState()
        UploadStatusObserver.clearAllUploadStreams()
        stopForegroundSafely(stopService = false)
        clearUploadNotificationSettled()
        stopSelf()
    }

    // ---- Queue logic ----

    /**
     * Enqueues an upload request.
     * Each task waits for an available slot via [activeFileSemaphore], queuing automatically when the limit is reached.
     * The foreground notification is a fixed "Uploading" keep-alive notification that doesn't update with task status.
     */
    private fun enqueueUpload(
        uploadId: String,
        fileUri: Uri,
        fileName: String?,
        fileUseType: FilePurpose?,
        encrypt: Boolean = true,
        thumbnailFile: File? = null,
    ) {
        // If a task with the same ID already exists, cancel it first
        activeJobs[uploadId]?.cancel()

        UploadStatusObserver.emitStatus(UploadStatus.Queued(uploadId))

        val request = UploadRequest(
            uploadId = uploadId,
            fileUri = fileUri,
            fileName = fileName,
            fileUseType = fileUseType ?: FilePurpose.CHAT,
            encrypt = encrypt,
            thumbnailFile = thumbnailFile,
        )

        val job = serviceScope.launch {
            // Wait for an available slot (only after other tasks finish)
            activeFileSemaphore.withPermit {
                // Start the upload
                UploadStatusObserver.emitStatus(UploadStatus.Preparing(uploadId))

                fileUploader.uploadFile(request)
                    .onEach { status ->
                        L.i("Uploader enqueueUpload() onEach id=$uploadId status=$status")
                        UploadStatusObserver.emitStatus(status)
                    }
                    .onCompletion { exception ->
                        L.i("Uploader enqueueUpload() onCompletion id=$uploadId ex=$exception")
                        // Cancellations (cancelUpload/cancelAllUploads/duplicate enqueue) already emitted their own terminal state;
                        // only emit Failed here for non-cancellation exceptions, to avoid reporting cancellation as failure.
                        if (exception != null && exception !is CancellationException) {
                            val failedStatus = UploadStatus.Completed(
                                UploadResult.Failed(uploadId = uploadId, error = exception)
                            )
                            UploadStatusObserver.emitStatus(failedStatus)
                        }
                        delay(500L)
                        cleanupUpload(uploadId)
                    }
                    .launchIn(this)
                    .join()
            }
        }

        activeJobs[uploadId] = job
        syncActiveUploadState()
    }

    /**
     * Syncs the current number of unfinished tasks to [UploadStateManager] so the business layer (e.g. the account switch guard) can query it.
     *
     * [activeJobs].size is the source of truth: it covers each task from enqueue (put) to cleanup (remove),
     * both queued (waiting on the semaphore) and running. Can't add [queuedCount] -- it is only decremented when a permit
     * is acquired, so cancelling a still-queued task doesn't decrement it, leaking the count and permanently reporting "Uploading".
     */
    private fun syncActiveUploadState() {
        UploadStateManager.updateActiveCount(activeJobs.size)
    }

    private fun ensureServiceForeground() {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        startForegroundSafely(
            FOREGROUND_NOTIFICATION_ID,
            notificationManager.createUploadingNotification(),
            fgsType,
        )
    }

    private fun cancelUpload(uploadId: String) {
        L.i("Uploader FileUploadService cancelUpload() uploadId=$uploadId")
        activeJobs[uploadId]?.cancel()
        UploadStatusObserver.emitStatus(
            UploadStatus.Completed(UploadResult.Cancelled(uploadId))
        )
        cleanupUpload(uploadId)
    }

    private fun cancelAllUploads() {
        activeJobs.keys.forEach { id ->
            UploadStatusObserver.emitStatus(UploadStatus.Completed(UploadResult.Cancelled(id)))
        }
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        syncActiveUploadState()
        UploadStatusObserver.clearAllUploadStreams()
        L.i("Uploader cancelAllUploads() stopForeground")
        stopForegroundSafely(lastStartId)
        clearUploadNotificationSettled()
    }

    private fun cleanupUpload(uploadId: String) {
        activeJobs.remove(uploadId)
        syncActiveUploadState()
        UploadStatusObserver.removeUploadStream(uploadId)
        L.i("Uploader cleanupUpload() id=$uploadId remaining=${activeJobs.size}")
        if (activeJobs.isEmpty()) {
            L.i("Uploader cleanupUpload() all done, stopForeground")
            stopForegroundSafely(lastStartId)
            clearUploadNotificationSettled()
        }
    }

    /**
     * Clears the foreground keep-alive notification: cancel once immediately, then again after 1 second if there are no active tasks.
     * Must be called after stopForeground.
     *
     * Observed on Android 16 (Pixel): while the app is in the foreground, stopForeground(REMOVE) on a reused service instance
     * doesn't remove the notification; instead it asynchronously strips the FGS flag and re-enqueues the notification as a regular ongoing one; an immediate
     * cancel races with this system-side async flow and fails (cancel is silently ignored while the notification is still an active FGS,
     * or it gets re-enqueued by the system after removal). Also, service destruction via stopSelf is delayed by minutes while the app is in the foreground,
     * so the onDestroy fallback is too late. The delayed cancel runs after the system state settles and reliably works in testing; it checks
     * for no active tasks first to avoid removing the foreground notification of a new task that starts right after.
     */
    private fun clearUploadNotificationSettled() {
        notificationManager.cancelNotification(FOREGROUND_NOTIFICATION_ID)
        serviceScope.launch {
            delay(1000L)
            if (activeJobs.isEmpty()) {
                L.i("Uploader clearUploadNotificationSettled() delayed re-cancel")
                notificationManager.cancelNotification(FOREGROUND_NOTIFICATION_ID)
            }
        }
    }

    private fun stopIfIdle() {
        if (activeJobs.isEmpty()) {
            stopForegroundSafely(lastStartId)
        }
    }

    /**
     * Dynamically adjusts the concurrency limit.
     * Only replaces the file-level gate, so running and new tasks don't hold different chunk pools.
     */
    private fun updateMaxConcurrent(max: Int) {
        if (max == currentMaxConcurrent || max < 1) return
        L.i("Uploader updateMaxConcurrent() $currentMaxConcurrent -> $max")
        currentMaxConcurrent = max
        activeFileSemaphore = Semaphore(max)
    }
}
