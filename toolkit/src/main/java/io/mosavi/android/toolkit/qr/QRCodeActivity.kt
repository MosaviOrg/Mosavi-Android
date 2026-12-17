package io.mosavi.android.toolkit.qr

import android.content.Context
import android.content.Intent
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.DrawableUtils
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.databinding.ActivityQrCodeBinding
import io.mosavi.android.toolkit.qr.vm.QRCodeVM
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno


class QRCodeActivity : BaseVMActivity<QRCodeVM, ActivityQrCodeBinding>() {

    @AttrValueAutowiredAnno
    var type: String? = null

    @AttrValueAutowiredAnno
    var groupContent: String? = null

    @AttrValueAutowiredAnno
    var groupId: String? = null

    @AttrValueAutowiredAnno
    var createdAt: Long = 0

    companion object {
        const val EXTRA_TYPE_USER = "user"
        const val EXTRA_TYPE_GROUP = "group"
        const val EXTRA_TYPE_CHANNEL = "channel"

        fun intent(
            context: Context,
            type: String,
        ): Intent {
            return Intents.Builder().setClass(context, QRCodeActivity::class.java).add("type", type)
                .toIntent()
        }

        fun intentGroup(
            context: Context, groupId: String?, groupContent: String? = null, createdAt: Long
        ): Intent {
            return Intents.Builder().setClass(context, QRCodeActivity::class.java)
                .add("type", EXTRA_TYPE_GROUP).add("groupId", groupId).add("createdAt", createdAt)
                .add("groupContent", groupContent).toIntent()
        }

        fun intentChannel(
            context: Context, groupId: String?, groupContent: String
        ): Intent {
            return Intents.Builder().setClass(context, QRCodeActivity::class.java)
                .add("type", EXTRA_TYPE_CHANNEL)
                .add("groupId", groupId)
                .add("groupContent", groupContent).toIntent()
        }
    }

    override fun obtainViewModel(): QRCodeVM {
        return createViewModel<QRCodeVM>().value
    }

    override fun loadData() {
        val size = 278.dp2px()
        if (type == EXTRA_TYPE_USER) {
            binding.myQrCodeToolbar.initToolbar(
                R.string.share_qr_code_page_title, false
            ) {
                onBackPressedDispatcher.onBackPressed()
            }
            binding.qrCodeGroupName.gone()
            binding.qrCodeGroupAvatar.gone()
            binding.userInfoLayout.visible()
            UserManager.getCurrentUserProfile()?.let {
                binding.tvUserName.text = it.getShowName()
                binding.tvUserAddress.text = it.location
                binding.ivAvatar.avatar(null, it.picture)
                val bitmap = viewModel.generateQRCode(
                    "${getString(R.string.NOSTR_SCHEME)}:${EncodingUtils.hexToNpub(it.pubkey)}",
                    size,
                    size
                )
                binding.qrCodeImage.setImageBitmap(bitmap)
            }
        } else if (type == EXTRA_TYPE_GROUP) {
            binding.userInfoLayout.gone()
            binding.qrCodeGroupName.visible()
            binding.qrCodeGroupAvatar.visible()
            val date = TimeUtils.conversationRoomTime(createdAt + 60 * 60 * 24 * 7)
            binding.shareQrCo.text =
                "${getString(R.string.group_detail_QR_code_valid_date)}($date), ${getString(R.string.group_detail_QR_code_update)}"
            val meta = GroupMetadataRepo.instance.querySync(groupId)
            binding.qrCodeGroupAvatar.avatarGroup(meta?.picture)
            binding.myQrCodeToolbar.initToolbar("", false) {
                onBackPressedDispatcher.onBackPressed()
            }
            binding.qrCodeGroupName.text =
                "${getString(R.string.contacts_group_chats_title)}: ${meta?.name}"
            groupContent?.let {
                val bitmap = viewModel.generateQRCode(
                    it, size, size
                )
                binding.qrCodeImage.setImageBitmap(bitmap)
            }
        } else if (type == EXTRA_TYPE_CHANNEL) {
            binding.userInfoLayout.gone()
            binding.qrCodeGroupName.visible()
            binding.qrCodeGroupAvatar.visible()
            binding.shareQrCo.text = getStr(R.string.channel_profile_qr_code_scan_version_required_tip)
            binding.myQrCodeToolbar.initToolbar("", false) {
                onBackPressedDispatcher.onBackPressed()
            }
            val channel = ChannelMetadataRepo.instance.query(groupId)
            binding.qrCodeGroupAvatar.avatarChannel(channel?.picture)
            binding.qrCodeGroupName.text = channel?.name
            groupContent?.let {
                val bitmap = viewModel.generateQRCode(
                    it, size, size
                )
                binding.qrCodeImage.setImageBitmap(bitmap)
            }
        }

        binding.tvScan.setOnClickListener {
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
                return@setOnClickListener
            }
            startActivity(QRScanActivity.intent(this))
        }
        binding.tvSaveImage.setOnClickListener {
            FileSaver.saveBitmap(
                DrawableUtils.viewSnapshot(binding.qrCodeContainer),
                this,
                { path ->
                    ToasterExt.save()
                },
                {
                    Toaster.show(R.string.image_preview_image_save_failed)
                })
        }
    }


    override fun obtainViewBinding(): ActivityQrCodeBinding {
        return ActivityQrCodeBinding.inflate(layoutInflater)
    }

}