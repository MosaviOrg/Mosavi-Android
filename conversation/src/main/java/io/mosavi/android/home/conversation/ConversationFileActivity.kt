package io.mosavi.android.home.conversation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.model.FileType
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.ActivityConversationFileInfoBinding
import io.mosavi.android.media_preview.util.FileSaver
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import java.io.File
import java.net.URLConnection

class ConversationFileActivity : BaseActivity<ActivityConversationFileInfoBinding>() {

    @AttrValueAutowiredAnno
    var fileName: String? = null

    @AttrValueAutowiredAnno
    var fileSize: String? = null

    @AttrValueAutowiredAnno
    var filePath: String? = null

    companion object {
        fun intent(
            context: Context, fileName: String?, filePath: String?, fileSize: String?
        ): Intent {
            return Intents.Builder().setClass(context, ConversationFileActivity::class.java)
                .add("fileName", fileName).add("fileSize", fileSize).add("filePath", filePath)
                .toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityConversationFileInfoBinding {
        return ActivityConversationFileInfoBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.conversationFileToolbar.initToolbar("", false) {
            onBackPressedDispatcher.onBackPressed()
        }
        val type = FileType.resolveFileType(fileName)
        binding.conversationFileIcon.setImageResource(FileType.fileIconRes(type, false))
        binding.conversationFileName.text = fileName
        binding.conversationFileSize.text =
            "${getString(R.string.chat_file_detail_file_size)}: $fileSize"
        binding.conversationFileOpen.text =
            getString(R.string.chat_file_detail_open_with_another_app)
        val uri = if (filePath?.startsWith("content://") == true) {
            filePath?.toUri()
        } else {
            FileUtils.fileToContentUri(File(filePath ?: ""))
        }
        var mimeType = "*/*"
        try {
            mimeType = if (filePath?.startsWith("content://") == true) {
                uri?.let { contentResolver.getType(it) } ?: "*/*"
            } else {
                URLConnection.guessContentTypeFromName(filePath)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        binding.conversationFilePathHint.text = getFilePath(mimeType)
        binding.conversationFileOpen.setOnSingleClickListener {
            openFile(uri, mimeType)
        }
    }

    private fun getFilePath(mimeType: String?): String {
        return getString(R.string.chat_file_detail_saved_path) +
                File.separatorChar + FileSaver.getSaveFilePath(mimeType) + File.separatorChar + fileName
    }

    private fun openFile(uri: Uri?, mimeType: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

}