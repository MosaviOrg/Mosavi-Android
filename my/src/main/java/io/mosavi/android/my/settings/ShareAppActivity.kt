package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.DrawableUtils
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.vm.EmptyBaseVM
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.my.databinding.ActivityShareAppBinding
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.toolkit.qr.util.QrCodeUtils
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch


class ShareAppActivity : BaseVMActivity<EmptyBaseVM, ActivityShareAppBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, ShareAppActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel() = createViewModel<EmptyBaseVM>().value

    override fun loadData() {
        binding.shareAppToolbar.setTitleColor(R.color.white_1)
        binding.shareAppToolbar.setBackIcon(R.drawable.ic_back_white)
        binding.shareAppToolbar.initToolbar(
            getStr(io.mosavi.android.my.R.string.settings_app_share_scan_to_download_page_title),
            false
        ) {
            finish()
        }
        lifecycleScope.launch {
            val size = 225.dp2px()
            val qr = QrCodeUtils.generateQRCode(
                "${MossSDK.BASE_URL}/share",
                size,
                size
            )
            binding.shareAppShowQr.setImageBitmap(qr)
            binding.shareAppSaveQr.setImageBitmap(qr)
            binding.shareAppSave.setOnClickListener {
                FileSaver.saveBitmap(
                    DrawableUtils.viewSnapshot(binding.shareAppSaveImage),
                    this@ShareAppActivity,
                    { path ->
                        ToasterExt.save()
                    },
                    {
                        Toaster.show(io.mosavi.android.toolkit.R.string.image_preview_image_save_failed)
                    })
            }
        }
    }

    override fun obtainViewBinding(): ActivityShareAppBinding {
        return ActivityShareAppBinding.inflate(layoutInflater)
    }
}