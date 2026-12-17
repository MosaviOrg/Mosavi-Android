package io.mosavi.android.media_preview.uploader

import android.content.Context
import android.net.Uri
import android.util.Base64
import io.mosavi.android.media_preview.model.hasAllPartsUploaded
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.coroutines.DispatcherProvider
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.model.res.isSuccess
import io.mosavi.android.sdk.util.FileEncryptUtils
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.ceil

internal class FileUploader(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val chunkUploadPool: ChunkUploadPool,
    private val uploadConfig: UploadConfig = UploadConfig(),
) {

    fun uploadFile(uploadRequest: UploadRequest): Flow<UploadStatus> = callbackFlow {
        try {
            send(UploadStatus.Preparing(uploadRequest.uploadId))

            // 1. Parse file metadata
            val fileInfo = uploadRequest.fileUri.parseFileInfo(
                context = context,
                fileName = uploadRequest.fileName,
                mimeType = uploadRequest.mimeType,
            )
            val (fileName, fileSize, mimeType) = fileInfo
            L.i("Uploader uploadFile() id=${uploadRequest.uploadId} name=$fileName size=$fileSize mime=$mimeType encrypt=${uploadRequest.encrypt}")

            val uploadFileUri = uploadRequest.fileUri

            // 2. Compute the file's SHA-256
            val fileHashHex = uploadFileUri.calculateSha256(context)
            val fileHashBytes = FileEncryptUtils.hexToBytes(fileHashHex)
            L.i("Uploader uploadFile() fileHash=$fileHashHex")

            if (uploadRequest.encrypt) {
                val isVideo = mimeType.startsWith("video/", ignoreCase = true)
                val chunkSize = if (isVideo) uploadConfig.videoSubChunkSize else uploadConfig.nonVideoChunkSize
                val encryptedFileSaltBytes = try {
                    resolveEncryptedFileSaltBytes()
                } catch (e: Exception) {
                    val failure = encryptedFileSaltFailure(uploadRequest.uploadId, e)
                    trySend(UploadStatus.Completed(failure))
                    close()
                    return@callbackFlow
                }
                val fileId = FileEncryptUtils.computeFileId(
                    fileHashBytes = fileHashBytes,
                    chunkSize = chunkSize,
                    clientKeySaltBytes = encryptedFileSaltBytes,
                )
                L.i("Uploader uploadFile() fileId=$fileId encrypt=true isVideo=$isVideo chunkSize=$chunkSize")
                uploadEncrypted(
                    uploadRequest = uploadRequest,
                    uploadFileUri = uploadFileUri,
                    fileName = fileName,
                    fileSize = fileSize,
                    mimeType = mimeType,
                    fileHashBytes = fileHashBytes,
                    encryptedFileSaltBytes = encryptedFileSaltBytes,
                    fileId = fileId,
                    chunkSize = chunkSize,
                    isVideo = isVideo,
                )
            } else {
                L.i("Uploader uploadFile() encrypt=false")
                uploadPlain(uploadRequest, uploadFileUri, fileName, fileSize, mimeType, fileHashHex)
            }

        } catch (e: CancellationException) {
            L.e(e, "Uploader uploadFile() canceled id=${uploadRequest.uploadId}")
            trySend(UploadStatus.Completed(UploadResult.Cancelled(uploadRequest.uploadId)))
            close()
        } catch (e: Exception) {
            L.e(e, "Uploader uploadFile() failed id=${uploadRequest.uploadId}")
            trySend(UploadStatus.Completed(
                UploadResult.Failed(uploadId = uploadRequest.uploadId, error = e)
            ))
            close()
        }
    }.flowOn(dispatchers.io)

    /** Encrypted upload flow */
    private suspend fun ProducerScope<UploadStatus>.uploadEncrypted(
        uploadRequest: UploadRequest,
        uploadFileUri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        fileHashBytes: ByteArray,
        encryptedFileSaltBytes: ByteArray,
        fileId: String,
        chunkSize: Long,
        isVideo: Boolean,
    ) {
        // Derive the encryption key
        val fileKey = FileEncryptUtils.deriveFileKey(fileHashBytes, chunkSize, encryptedFileSaltBytes)
        val baseNonce = FileEncryptUtils.deriveBaseNonce(fileHashBytes, chunkSize, encryptedFileSaltBytes)
        val fileKeyBase64 = Base64.encodeToString(fileKey, Base64.NO_WRAP)

        val videoUploadPlan = if (isVideo) {
            EncryptedVideoUploadPlan.create(
                originalSize = fileSize,
                cryptoChunkSize = chunkSize,
            )
        } else {
            null
        }
        val totalChunks = videoUploadPlan?.totalCryptoChunks
            ?: ceil(fileSize.toDouble() / chunkSize).toInt().coerceAtLeast(1)
        L.i("Uploader uploadEncrypted() totalChunks=$totalChunks videoUploadPlan=$videoUploadPlan")

        var originalFilePath: String?
        var originalS3Key: String?

        // Instant upload check
        val checkResp = FileUploadRepository.checkUploadFile(fileId)
        val checkData = checkResp.data
        if (!checkResp.isSuccess() || checkData == null) {
            send(
                UploadStatus.Completed(
                    UploadResult.Failed(
                        uploadId = uploadRequest.uploadId,
                        code = checkResp.code,
                        message = checkResp.msg,
                        error = RuntimeException("checkUploadFile failed: ${checkResp.msg}")
                    )
                )
            )
            close()
            return
        }
        if (checkData.exists) {
            originalFilePath = checkData.path
            originalS3Key = checkData.key
            L.i("Uploader uploadEncrypted() instant upload hit path=$originalFilePath")
        } else {
            // Build headers
            val header = FileEncryptUtils.buildHeader(chunkSize, totalChunks, fileSize, baseNonce)

            // Initialize the multipart upload
            val encryptedSize = videoUploadPlan?.encryptedSize
                ?: FileEncryptUtils.computeEncryptedSize(fileSize, totalChunks)
            val initPartSize = videoUploadPlan?.initPartSize ?: ChunkReader.NON_VIDEO_CHUNK_SIZE
            val initResp = FileUploadRepository.initUploadFile(
                fileId = fileId,
                fileName = fileName,
                fileSize = encryptedSize,
                contentType = mimeType,
                partSize = initPartSize,
            )
            if (!initResp.isSuccess() || initResp.data == null) {
                throw RuntimeException("initUploadFile failed: ${initResp.msg}")
            }
            val initData = initResp.data!!
            if (!initData.hasAllPartsUploaded()) {
                val presignedUrls = initData.presignedUrls.orEmpty()
                if (presignedUrls.isEmpty()) {
                    throw RuntimeException("initUploadFile returned empty presignedUrls before all encrypted parts were uploaded")
                }

                uploadWithChunkPipeline(
                    presignedUrls = presignedUrls,
                    chunkUploadPool = chunkUploadPool,
                    prepareChunk = { urlData ->
                        ensureActive()
                        val uploadData = if (videoUploadPlan != null) {
                            withContext(dispatchers.io) {
                                context.contentResolver.openInputStream(uploadFileUri)?.use { stream ->
                                    EncryptedVideoUploadPartBuilder.build(
                                        inputStream = stream,
                                        plan = videoUploadPlan,
                                        partNumber = urlData.partNumber,
                                        originalSize = fileSize,
                                        header = header,
                                        fileKey = fileKey,
                                        baseNonce = baseNonce,
                                    )
                                } ?: throw RuntimeException("Failed to open Uri for partNumber=${urlData.partNumber}")
                            }
                        } else {
                            val chunkIndex = urlData.partNumber - 1
                            val plaintext = withContext(dispatchers.io) {
                                context.contentResolver.openInputStream(uploadFileUri)?.use { stream ->
                                    ChunkReader.readPartData(stream, urlData.partNumber, chunkSize)
                                } ?: throw RuntimeException("Failed to open Uri for partNumber=${urlData.partNumber}")
                            }
                            val chunkNonce = FileEncryptUtils.deriveChunkNonce(baseNonce, chunkIndex)
                            val encrypted = withContext(dispatchers.io) {
                                FileEncryptUtils.aesGcmEncrypt(plaintext, fileKey, chunkNonce)
                            }
                            if (chunkIndex == 0) header + encrypted else encrypted
                        }
                        PreparedChunk(
                            partNumber = urlData.partNumber,
                            presignedUrl = urlData.url,
                            data = uploadData,
                        )
                    },
                    uploadChunk = { preparedChunk ->
                        val putOk = withContext(dispatchers.io) {
                            FileUploadRepository.putChunkToPresignedUrl(preparedChunk.presignedUrl, preparedChunk.data)
                        }
                        if (!putOk) {
                            throw RuntimeException("PUT encrypted chunk partNumber=${preparedChunk.partNumber} failed")
                        }
                    },
                )
            } else {
                L.i("Uploader uploadEncrypted() all parts already uploaded, complete directly fileId=$fileId")
            }

            // Merge chunks
            ensureActive()
            val completeResp = FileUploadRepository.completeUpload(fileId = fileId)
            val completeData = completeResp.data
            if (!completeResp.isSuccess() || completeData == null) {
                throw RuntimeException("completeUpload failed: ${completeResp.msg}")
            }
            originalFilePath = completeData.path
            originalS3Key = completeData.key
        }

        // Upload the thumbnail (atomic: the whole upload fails if the thumbnail fails)
        var thumbnailPath: String? = null
        val thumbnailFile = uploadRequest.thumbnailFile
        if (thumbnailFile != null && thumbnailFile.exists()) {
            thumbnailPath = uploadThumbnailEncrypted(
                thumbnailFile = thumbnailFile,
                originalFileId = fileId,
                fileKey = fileKey,
                chunkSize = uploadConfig.nonVideoChunkSize,
                uploadId = uploadRequest.uploadId
            )
            if (thumbnailPath == null) {
                return
            }
        }

        send(UploadStatus.Completed(UploadResult.Success(
            uploadId = uploadRequest.uploadId,
            data = FileUploadRes(
                chunkIndex = 0,
                uploadedChunks = emptyList(),
                uploadId = uploadRequest.uploadId,
                filePath = originalFilePath,
                s3Key = originalS3Key,
                cover = null,
                fileKey = fileKeyBase64,
                thumbnailPath = thumbnailPath,
            )
        )))
        close()
    }

    /** Unencrypted upload flow (legacy logic) */
    private suspend fun ProducerScope<UploadStatus>.uploadPlain(
        uploadRequest: UploadRequest,
        uploadFileUri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        fileHashHex: String,
    ) {
        var originalFilePath: String?
        var originalS3Key: String?

        // Instant upload check
        val checkResp = FileUploadRepository.checkUploadFile(fileHashHex)
        val checkData = checkResp.data
        if (!checkResp.isSuccess() || checkData == null) {
            send(
                UploadStatus.Completed(
                    UploadResult.Failed(
                        uploadId = uploadRequest.uploadId,
                        code = checkResp.code,
                        message = checkResp.msg,
                        error = RuntimeException("checkUploadFile failed: ${checkResp.msg}")
                    )
                )
            )
            close()
            return
        }
        if (checkData.exists) {
            originalFilePath = checkData.path
            originalS3Key = checkData.key
            L.i("Uploader uploadPlain() instant upload hit path=$originalFilePath")
        } else {
            // Initialize the multipart upload (plaintext size)
            val initResp = FileUploadRepository.initUploadFile(fileHashHex, fileName, fileSize, mimeType)
            if (!initResp.isSuccess() || initResp.data == null) {
                throw RuntimeException("initUploadFile failed: ${initResp.msg}")
            }
            val initData = initResp.data!!
            val partSize = initData.partSize
            if (!initData.hasAllPartsUploaded()) {
                val presignedUrls = initData.presignedUrls.orEmpty()
                if (presignedUrls.isEmpty()) {
                    throw RuntimeException("initUploadFile returned empty presignedUrls before all plain parts were uploaded")
                }

                uploadWithChunkPipeline(
                    presignedUrls = presignedUrls,
                    chunkUploadPool = chunkUploadPool,
                    prepareChunk = { urlData ->
                        ensureActive()
                        val plaintext = withContext(dispatchers.io) {
                            context.contentResolver.openInputStream(uploadFileUri)?.use { stream ->
                                ChunkReader.readPartData(stream, urlData.partNumber, partSize)
                            } ?: throw RuntimeException("Failed to open Uri for partNumber=${urlData.partNumber}")
                        }
                        PreparedChunk(
                            partNumber = urlData.partNumber,
                            presignedUrl = urlData.url,
                            data = plaintext,
                        )
                    },
                    uploadChunk = { preparedChunk ->
                        val putOk = withContext(dispatchers.io) {
                            FileUploadRepository.putChunkToPresignedUrl(preparedChunk.presignedUrl, preparedChunk.data)
                        }
                        if (!putOk) {
                            throw RuntimeException("PUT plain chunk partNumber=${preparedChunk.partNumber} failed")
                        }
                    },
                )
            } else {
                L.i("Uploader uploadPlain() all parts already uploaded, complete directly fileId=$fileHashHex")
            }

            // Merge chunks
            ensureActive()
            val completeResp = FileUploadRepository.completeUpload(fileId = fileHashHex)
            val completeData = completeResp.data
            if (!completeResp.isSuccess() || completeData == null) {
                throw RuntimeException("completeUpload failed: ${completeResp.msg}")
            }
            originalFilePath = completeData.path
            originalS3Key = completeData.key
        }

        // Upload the thumbnail (atomic: the whole upload fails if the thumbnail fails)
        var thumbnailPath: String? = null
        val thumbnailFile = uploadRequest.thumbnailFile
        if (thumbnailFile != null && thumbnailFile.exists()) {
            thumbnailPath = uploadThumbnailPlain(
                thumbnailFile = thumbnailFile,
                originalFileHash = fileHashHex,
                uploadId = uploadRequest.uploadId
            )
            if (thumbnailPath == null) {
                return
            }
        }

        send(UploadStatus.Completed(UploadResult.Success(
            uploadId = uploadRequest.uploadId,
            data = FileUploadRes(
                chunkIndex = 0,
                uploadedChunks = emptyList(),
                uploadId = uploadRequest.uploadId,
                filePath = originalFilePath,
                s3Key = originalS3Key,
                cover = null,
                fileKey = null,
                thumbnailPath = thumbnailPath,
            )
        )))
        close()
    }

    /** Uploads an encrypted thumbnail; fileKey is shared with the original, base_nonce is derived from the thumbnail's own hash */
    private suspend fun ProducerScope<UploadStatus>.uploadThumbnailEncrypted(
        thumbnailFile: File,
        originalFileId: String,
        fileKey: ByteArray,
        chunkSize: Long,
        uploadId: String,
    ): String? {
        val thumbFileId = "${originalFileId}_thumb"
        val thumbBytes = withContext(dispatchers.io) { thumbnailFile.readBytes() }
        val thumbSize = thumbBytes.size.toLong()
        val thumbFileName = thumbnailFile.name
        val thumbMimeType = "image/jpeg"

        L.i("Uploader uploadThumbnailEncrypted() thumbFileId=$thumbFileId size=$thumbSize")

        // Instant upload check
        val checkResp = FileUploadRepository.checkUploadFile(thumbFileId)
        val checkData = checkResp.data
        if (!checkResp.isSuccess() || checkData == null) {
            send(
                UploadStatus.Completed(
                    UploadResult.Failed(
                        uploadId = uploadId,
                        code = checkResp.code,
                        message = checkResp.msg,
                        error = RuntimeException("checkUploadFile for thumbnail failed: ${checkResp.msg}")
                    )
                )
            )
            close()
            return null
        }
        if (checkData.exists) {
            L.i("Uploader uploadThumbnailEncrypted() instant upload hit")
            return checkData.path ?: ""
        }

        // Derive base_nonce from the thumbnail's own hash so nonces are unique under the same fileKey
        val thumbHashBytes = withContext(dispatchers.io) {
            MessageDigest.getInstance("SHA-256").digest(thumbBytes)
        }
        val thumbSaltBytes = try {
            resolveEncryptedFileSaltBytes()
        } catch (e: Exception) {
            send(UploadStatus.Completed(encryptedFileSaltFailure(uploadId, e)))
            close()
            return null
        }
        val thumbBaseNonce = FileEncryptUtils.deriveBaseNonce(thumbHashBytes, chunkSize, thumbSaltBytes)
        val totalChunks = ceil(thumbSize.toDouble() / chunkSize).toInt().coerceAtLeast(1)
        val header = FileEncryptUtils.buildHeader(chunkSize, totalChunks, thumbSize, thumbBaseNonce)
        val encryptedSize = FileEncryptUtils.computeEncryptedSize(thumbSize, totalChunks)

        val initResp = FileUploadRepository.initUploadFile(thumbFileId, thumbFileName, encryptedSize, thumbMimeType)
        if (!initResp.isSuccess() || initResp.data == null) {
            throw RuntimeException("initUploadFile for thumbnail failed: ${initResp.msg}")
        }
        val initData = initResp.data!!

        if (!initData.hasAllPartsUploaded()) {
            val presignedUrls = initData.presignedUrls.orEmpty()
            if (presignedUrls.isEmpty()) {
                throw RuntimeException("initUploadFile returned empty presignedUrls before all encrypted thumbnail parts were uploaded")
            }

            for (urlData in presignedUrls) {
                val chunkIndex = urlData.partNumber - 1
                val chunkNonce = FileEncryptUtils.deriveChunkNonce(thumbBaseNonce, chunkIndex)
                val encrypted = withContext(dispatchers.io) {
                    FileEncryptUtils.aesGcmEncrypt(thumbBytes, fileKey, chunkNonce)
                }
                val uploadData = if (chunkIndex == 0) header + encrypted else encrypted

                val putOk = withContext(dispatchers.io) {
                    FileUploadRepository.putChunkToPresignedUrl(urlData.url, uploadData)
                }
                if (!putOk) {
                    throw RuntimeException("PUT thumbnail chunk partNumber=${urlData.partNumber} failed")
                }
            }
        } else {
            L.i("Uploader uploadThumbnailEncrypted() all parts already uploaded, complete directly fileId=$thumbFileId")
        }

        val completeResp = FileUploadRepository.completeUpload(fileId = thumbFileId)
        val completeData = completeResp.data
        if (!completeResp.isSuccess() || completeData == null) {
            throw RuntimeException("completeUpload for thumbnail failed: ${completeResp.msg}")
        }
        L.i("Uploader uploadThumbnailEncrypted() done path=${completeData.path}")
        return completeData.path
    }

    /** Uploads a plaintext thumbnail */
    private suspend fun ProducerScope<UploadStatus>.uploadThumbnailPlain(
        thumbnailFile: File,
        originalFileHash: String,
        uploadId: String,
    ): String? {
        val thumbFileId = "${originalFileHash}_thumb"
        val thumbBytes = withContext(dispatchers.io) { thumbnailFile.readBytes() }
        val thumbSize = thumbBytes.size.toLong()
        val thumbFileName = thumbnailFile.name
        val thumbMimeType = "image/jpeg"

        L.i("Uploader uploadThumbnailPlain() thumbFileId=$thumbFileId size=$thumbSize")

        // Instant upload check
        val checkResp = FileUploadRepository.checkUploadFile(thumbFileId)
        val checkData = checkResp.data
        if (!checkResp.isSuccess() || checkData == null) {
            send(
                UploadStatus.Completed(
                    UploadResult.Failed(
                        uploadId = uploadId,
                        code = checkResp.code,
                        message = checkResp.msg,
                        error = RuntimeException("checkUploadFile for thumbnail failed: ${checkResp.msg}")
                    )
                )
            )
            close()
            return null
        }
        if (checkData.exists) {
            L.i("Uploader uploadThumbnailPlain() instant upload hit")
            return checkData.path ?: ""
        }

        val initResp = FileUploadRepository.initUploadFile(thumbFileId, thumbFileName, thumbSize, thumbMimeType)
        if (!initResp.isSuccess() || initResp.data == null) {
            throw RuntimeException("initUploadFile for thumbnail failed: ${initResp.msg}")
        }
        val initData = initResp.data!!

        if (!initData.hasAllPartsUploaded()) {
            val presignedUrls = initData.presignedUrls.orEmpty()
            if (presignedUrls.isEmpty()) {
                throw RuntimeException("initUploadFile returned empty presignedUrls before all plain thumbnail parts were uploaded")
            }

            for (urlData in presignedUrls) {
                val putOk = withContext(dispatchers.io) {
                    FileUploadRepository.putChunkToPresignedUrl(urlData.url, thumbBytes)
                }
                if (!putOk) {
                    throw RuntimeException("PUT thumbnail chunk partNumber=${urlData.partNumber} failed")
                }
            }
        } else {
            L.i("Uploader uploadThumbnailPlain() all parts already uploaded, complete directly fileId=$thumbFileId")
        }

        val completeResp = FileUploadRepository.completeUpload(fileId = thumbFileId)
        val completeData = completeResp.data
        if (!completeResp.isSuccess() || completeData == null) {
            throw RuntimeException("completeUpload for thumbnail failed: ${completeResp.msg}")
        }
        L.i("Uploader uploadThumbnailPlain() done path=${completeData.path}")
        return completeData.path
    }

    private fun resolveEncryptedFileSaltBytes(): ByteArray {
        val encryptedFileSalt = MossSDK.envConfig?.encryptedFileSalt
        if (encryptedFileSalt.isNullOrBlank()) {
            throw IllegalStateException("Uploader encrypted upload failed: env.encryptedFileSalt is empty")
        }
        return try {
            FileEncryptUtils.parseClientKeySaltHex(encryptedFileSalt)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException(
                "Uploader encrypted upload failed: env.encryptedFileSalt is invalid",
                e,
            )
        }
    }

    private fun encryptedFileSaltFailure(uploadId: String, error: Exception): UploadResult.Failed {
        val message = error.message ?: "Uploader encrypted upload failed: env.encryptedFileSalt is invalid"
        L.e(error, message)
        return UploadResult.missingEncryptedFileSaltFailure(uploadId, message, error)
    }
}
