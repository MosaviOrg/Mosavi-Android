package io.mosavi.android.moments.manager

import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.DeleteMomentsPost
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.media_preview.uploader.FileUploadManager
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.moments.data.MomentsRepository
import io.mosavi.android.moments.model.EventSyncStatus
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.dto.TaskStatus
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.net.http.ApiHttpException
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MomentsMediaType
import io.mosavi.android.sdk.nostr.model.MomentsPost
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicBoolean

object PublishMomentsManager {

    private var eventStatus = ConcurrentLinkedDeque<EventSyncStatus>()

    fun publishMoments(post: CreateMomentsReq) {
        CoroutineScope(Dispatchers.IO).launch {
            TasksRepo.instance.create(Tasks().apply {
                type = TaskType.MOMENTS_POST.type
                status = TaskStatus.PENDING.status
                params = post.toJson()
                createdAt = System.currentTimeMillis()
                uuid = post.event.id
            })
            val postContent = post.event.content.fromJson<MomentsPost>()
            val medias = postContent?.mediaList
            eventStatus.add(EventSyncStatus(post.event.id, false, null))
            if (medias.isNullOrEmpty()) {
                publish(post)
            } else {
                val paths = medias.map { it.content.url }
                val uploadedFileUrls = ConcurrentHashMap<String, FileUploadRes>()
                val publishStarted = AtomicBoolean(false)
                coroutineScope {
                    medias.mapIndexed { index, media ->
                        async {
                            val path = paths[index]
                            val f = File(path)
                            L.d("PublishMomentsManager upload uri: $path")
                            val thumbnailFile = when (media.type) {
                                MomentsMediaType.IMAGE.type -> MediaUtil.createImageThumbnail(path)

                                MomentsMediaType.VIDEO.type -> MediaUtil.createVideoThumbnail(path)

                                else -> null
                            }

                            val upload = f.upload(
                                fileUseType = FilePurpose.MOMENTS,
                                thumbnailFile = thumbnailFile
                            )
                            addEventStatusUploadId(post.event.id, upload.uploadId)
                            upload.observeStatus(onSuccess = { result ->
                                result.data.filePath?.let { url ->
                                    FileCacheManager.writeFileMap(url, f.absolutePath)
                                    thumbnailFile?.let {
                                        FileCacheManager.writeFileMap(
                                            result.data.thumbnailPath ?: "",
                                            thumbnailFile.absolutePath
                                        )
                                    }
                                    uploadedFileUrls[path] = result.data
                                    L.d("PublishMomentsManager uri: $path, url: $url ${result.data.cover}")
                                    // The original path is fixed; concurrent or repeated callbacks can claim the right to publish only once.
                                    if (paths.all { uploadedFileUrls.containsKey(it) } &&
                                        publishStarted.compareAndSet(false, true)
                                    ) {
                                        medias.forEachIndexed { i, item ->
                                            val res = uploadedFileUrls.getValue(paths[i])
                                            L.d(res.toJson())
                                            item.content.url = res.filePath ?: ""
                                            // With the new chunked upload, the plain path's cover field is null and the thumbnail is actually in thumbnailPath;
                                            // read thumbnailPath first and fall back to cover for compatibility with the old API/encrypted path
                                            item.content.thumbnail = res.thumbnailPath ?: ""
                                        }
                                        postContent.mediaList = medias
                                        val content = postContent.toJson()
                                        val u = UserManager.getCurrentUserProfile()
                                        val oldId = post.event.id
                                        val task = TasksRepo.instance.queryByUUID(oldId)
                                        if (u != null && task != null) {
                                            // The original post wasn't deleted, so publishing can continue
                                            val keys = Keys(u.pubkey, u.secretKey)
                                            val ev = Event.recreateMomentsEvent(content, keys)
                                            post.event = ev
                                            changeEventSyncStatus(oldId, true, post.event.id)
                                            publish(post, oldId)
                                        }
                                    }
                                }
                            }, onFailed = { error ->
                                L.d(error.toString())
                                TasksRepo.instance.updateStatus(
                                    post.event.id, TaskStatus.FAILED
                                )
                            })
                        }
                    }.awaitAll()
                }
            }
        }
    }

    private suspend fun publish(post: CreateMomentsReq, oldId: String? = null) {
        MomentsRepository.postMoments(post).catchApiHttpException {
            TasksRepo.instance.updateStatus(post.event.id, TaskStatus.FAILED)
            oldId?.let {
                TasksRepo.instance.updateStatus(oldId, TaskStatus.FAILED)
            }
        }.collect {
            oldId?.let {
                TasksRepo.instance.deleteByUUID(oldId)
            }
            changeEventSyncStatus(post.event.id, true)
            TasksRepo.instance.deleteByUUID(post.event.id) {
                CoroutineEventBus.tryPost(it)
            }
        }
    }

    private fun changeEventSyncStatus(
        posId: String, syncSuccess: Boolean, nextEventId: String? = null
    ) {
        val events = mutableListOf<EventSyncStatus>()
        eventStatus.removeIf {
            if (it.eventId == posId) {
                it.syncSuccess = syncSuccess
                it.nextEventId = nextEventId
                events.add(it)
                true
            } else false
        }
        eventStatus.addAll(events)
    }

    private fun addEventStatusUploadId(posId: String, uploadId: String) {
        val events = mutableListOf<EventSyncStatus>()
        eventStatus.removeIf {
            if (it.eventId == posId) {
                it.uploadIds.add(uploadId)
                events.add(it)
                true
            } else false
        }
        eventStatus.addAll(events)
    }

    fun retryPublish(hostId: String) {
        TasksRepo.instance.queryByUUID(hostId)?.let { task ->
            task.params?.fromJson<CreateMomentsReq>()?.let { req ->
                TasksRepo.instance.deleteByUUID(hostId, false)
                CoroutineEventBus.tryPost(DeleteMomentsPost(hostId))
                val u = UserManager.getCurrentUserProfile()
                if (u == null) return
                val keys = Keys(u.pubkey, u.secretKey)
                val ev = Event.recreateMomentsEvent(req.event.content, keys)
                req.event = ev
                L.d("$hostId ${req.event.id}")
                publishMoments(req)
            }
        }
    }

    /**
     * Gets the associated ids of the current post
     * @param postId the post id
     * @return Pair<String?, String?> local id, cloud id
     */
    private fun getPostEventIds(postId: String): Pair<String?, String?> {
        var localId: String? = null
        var cloudId: String? = null
        val uploadIds = mutableListOf<String>()
        eventStatus.forEach { ev ->
            if (ev.eventId == postId) {
                if (ev.syncSuccess) {
                    localId = postId
                    cloudId = if (ev.nextEventId != null) ev.nextEventId else postId
                } else {
                    localId = postId
                }
                uploadIds.addAll(ev.uploadIds)
            } else if (ev.nextEventId == postId) {
                cloudId = postId
                localId = ev.eventId
                uploadIds.addAll(ev.uploadIds)
            }
        }
        if (uploadIds.isNotEmpty()) {
            uploadIds.forEach { id ->
                FileUploadManager.getInstance(MossSDK.getContext()).cancelUpload(id)
            }
        }
        if (localId == null) {
            localId = TasksRepo.instance.queryByUUID(postId)?.uuid
        }
        return Pair(localId, cloudId)
    }

    suspend fun deleteMomentsPost(
        postId: String,
        onSuccess: (() -> Unit),
        onFailed: ((error: ApiHttpException) -> Unit),
    ) {
        val ids = getPostEventIds(postId)
        val local = ids.first
        if (local != null) {
            val cloud = ids.second
            TasksRepo.instance.deleteByUUID(local)
            if (cloud != null) {
                MomentsRepository.deleteMomentsPost(cloud).catchApiHttpException {
                    onFailed(it)
                }.collect {
                    CoroutineEventBus.tryPost(DeleteMomentsPost(cloud))
                    onSuccess()
                }
            }
        } else {
            MomentsRepository.deleteMomentsPost(postId).catchApiHttpException {
                onFailed(it)
            }.collect {
                CoroutineEventBus.tryPost(DeleteMomentsPost(postId))
                onSuccess()
            }
        }
    }

}
