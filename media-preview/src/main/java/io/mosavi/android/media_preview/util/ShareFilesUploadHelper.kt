package io.mosavi.android.media_preview.util

import android.net.Uri
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.util.L
import io.mosavi.android.service_interface.contact.ContactShareFilesService
import com.xiaojinzi.component.impl.service.service
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.UUID

object ShareFilesUploadHelper {

    var uploadedFileUrls = mutableMapOf<Uri, FileUploadRes>()

    suspend fun uploadShareFiles(uris: ArrayList<Uri>?) {
        L.d("uploadShareFiles() uris: $uris")
        uris?.let { uriList ->
            uriList.forEach { uri -> uploadedFileUrls.remove(uri) }

            coroutineScope {
                uriList.map { uri ->
                    async {
                        val fileName = FileUtils.getFileName(uri) ?: UUID.randomUUID().toString()
                        L.d("uploadShareFiles() upload uri: $uri")

                        // Generate a thumbnail synchronously when sharing videos/images, so the recipient's message list can show it.
                        val thumbnailFile = when {
                            FileUtils.isVideo(uri) -> MediaUtil.createVideoThumbnail(uri)
                            FileUtils.isImage(uri) -> MediaUtil.createImageThumbnail(uri)
                            else -> null
                        }

                        uri.upload(
                            fileName = fileName,
                            fileUseType = FilePurpose.CHAT,
                            thumbnailFile = thumbnailFile,
                        ).observeStatus(
                            onSuccess = { result ->
                                result.data.filePath?.let { url ->
                                    FileUtils.writeUriToCache(uri, fileName)?.let { path ->
                                        FileCacheManager.writeFileMap(url, path)
                                    }
                                    uploadedFileUrls[uri] = result.data
                                    L.d("uploadShareFiles() uri: $uri, url: $url")
                                    var isCompleted = true
                                    uris.forEach { uri ->
                                        if (uploadedFileUrls[uri] == null) {
                                            isCompleted = false
                                        }
                                    }
                                    if (isCompleted) {
                                        val shareFilesService =
                                            ContactShareFilesService::class.service()
                                        shareFilesService?.onUploadCompleted()
                                    }
                                }
                            },
                            onFailed = { error ->
                                L.e("Upload failed for uri: $uri, error: ${error.error}")
                            }
                        )
                    }
                }.awaitAll()
            }
        }
    }
}
