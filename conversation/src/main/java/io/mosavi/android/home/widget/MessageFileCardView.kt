package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import com.airbnb.lottie.LottieDrawable
import io.mosavi.android.base.model.FileType
import io.mosavi.android.base.model.FileType.Companion.fileIconRes
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.databinding.LayoutMessageFileCardViewBinding
import io.mosavi.android.resource.LottieAssetNames
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.nostr.model.MESSAGE_FILE_LOADING

class MessageFileCardView(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var fileBinding =
        LayoutMessageFileCardViewBinding.inflate(LayoutInflater.from(context), this)

    private var paddingHor = 10.dp2px()
    private var paddingVer = 8.dp2px()

    init {
        setPadding(paddingHor, paddingVer, paddingHor, paddingVer)

    }

    fun setFileContent(fileName: String?, fileSize: String?, uri: String?) {
        setBackgroundResource(R.drawable.bg_container_radius)
        setFileCategory(fileName, uri)
        fileBinding.fileCardName.text = fileName
        fileBinding.fileCardSize.text = fileSize
    }

    fun setForwardFileContent(fileName: String?, fileSize: String?) {
        setBackgroundResource(R.drawable.bg_forward_container_radius)
        setFileCategory(fileName, "forward")
        fileBinding.fileCardName.text = fileName
        fileBinding.fileCardSize.text = fileSize
    }

    fun setFileCategory(fileName: String?, uri: String?) {
        val type = FileType.resolveFileType(fileName)
        when (uri) {
            null -> {
                showStaticIcon(true)
                fileBinding.fileCardIcon.setBackgroundResource(
                    fileIconRes(type, bg = true)
                )
            }

            MESSAGE_FILE_LOADING -> {
                fileBinding.fileCardIcon.setBackgroundResource(
                    fileIconRes(type, bg = true)
                )
                showLoadingIcon()
            }

            else -> {
                val isRemote = uri.startsWith("http")
                showStaticIcon(isRemote)
                fileBinding.fileCardIcon.setBackgroundResource(
                    fileIconRes(type, bg = isRemote)
                )
            }
        }
    }

    private fun showLoadingIcon() {
        fileBinding.fileCardDownload.visible()
        fileBinding.fileCardDownload.setAnimation(LottieAssetNames.IC_FILE_LOADING)
        fileBinding.fileCardDownload.progress = 0.1f
        fileBinding.fileCardDownload.playAnimation()
        fileBinding.fileCardDownload.repeatCount = LottieDrawable.INFINITE
    }

    private fun showStaticIcon(isRemote: Boolean) {
        fileBinding.fileCardDownload.cancelAnimation()
        if (isRemote) {
            fileBinding.fileCardDownload.setImageResource(R.drawable.ic_conversation_file_download)
            fileBinding.fileCardDownload.visible()
        } else {
            fileBinding.fileCardDownload.invisible()
        }
    }

}