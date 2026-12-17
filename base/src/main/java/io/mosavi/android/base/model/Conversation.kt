package io.mosavi.android.base.model

import io.mosavi.android.resource.R

data class ConversationSticky(var count: Int? = null)

enum class FileType {
    TXT, DOC, PDF, PPT, ZIP, IMAGE, AUDIO, VIDEO, OTHER;

    companion object {
        fun resolveFileType(fileName: String?): FileType {
            val ext = fileName
                ?.substringAfterLast('.', "")
                ?.lowercase()
                ?: return OTHER

            return when (ext) {
                "txt", "md", "rtf" -> TXT
                "doc", "docx" -> DOC
                "pdf" -> PDF
                "ppt", "pptx" -> PPT
                "zip", "rar", "7z", "tar", "gz" -> ZIP
                "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif" -> IMAGE
                "mp3", "wav", "flac", "aac", "ogg", "m4a", "amr" -> AUDIO
                "mp4", "mkv", "avi", "mov", "webm", "flv", "m4v", "3gp" -> VIDEO
                else -> OTHER
            }
        }

        fun fileIconRes(type: FileType, bg: Boolean): Int {
            return when (type) {
                TXT ->
                    if (bg) R.drawable.ic_conversation_media_file_bg else R.drawable.ic_conversation_txt_file

                DOC ->
                    if (bg) R.drawable.ic_conversation_word_file_bg else R.drawable.ic_conversation_word_file

                PPT ->
                    if (bg) R.drawable.ic_conversation_ppt_file_bg else R.drawable.ic_conversation_ppt_file

                PDF ->
                    if (bg) R.drawable.ic_conversation_pdf_file_bg else R.drawable.ic_conversation_pdf_file

                ZIP ->
                    if (bg) R.drawable.ic_conversation_zip_file_bg else R.drawable.ic_conversation_zip_file

                IMAGE ->
                    if (bg) R.drawable.ic_conversation_media_file_bg else R.drawable.ic_conversation_image_file

                AUDIO ->
                    if (bg) R.drawable.ic_conversation_media_file_bg else R.drawable.ic_conversation_audio_file

                VIDEO ->
                    if (bg) R.drawable.ic_conversation_media_file_bg else R.drawable.ic_conversation_video_file

                OTHER ->
                    if (bg) R.drawable.ic_conversation_default_file_bg else R.drawable.ic_conversation_default_file
            }
        }
    }
}