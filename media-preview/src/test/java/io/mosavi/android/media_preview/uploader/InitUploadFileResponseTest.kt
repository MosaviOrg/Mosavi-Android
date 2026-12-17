package io.mosavi.android.media_preview.uploader

import io.mosavi.android.media_preview.model.InitUploadFileResponse
import io.mosavi.android.media_preview.model.hasAllPartsUploaded
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InitUploadFileResponseTest {

    @Test
    fun `hasAllPartsUploaded returns true when completed parts reach total parts`() {
        val response = InitUploadFileResponse(
            uploadId = "upload-id",
            key = "files/test.jpg",
            totalParts = 1,
            partSize = 5_242_880,
            completedParts = listOf(1),
            presignedUrls = null,
        )

        assertTrue(response.hasAllPartsUploaded())
    }

    @Test
    fun `hasAllPartsUploaded returns false when completed parts are incomplete`() {
        val response = InitUploadFileResponse(
            uploadId = "upload-id",
            key = "files/test.jpg",
            totalParts = 2,
            partSize = 5_242_880,
            completedParts = listOf(1),
            presignedUrls = emptyList(),
        )

        assertFalse(response.hasAllPartsUploaded())
    }

    @Test
    fun `hasAllPartsUploaded returns false when presigned urls are missing but parts are incomplete`() {
        val response = InitUploadFileResponse(
            uploadId = "upload-id",
            key = "files/test.jpg",
            totalParts = 2,
            partSize = 5_242_880,
            completedParts = null,
            presignedUrls = null,
        )

        assertFalse(response.hasAllPartsUploaded())
    }
}
