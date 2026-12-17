package io.mosavi.android.home.adapter

import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.grid
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.util.AudioPlayer
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableTop
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.RecyclerItemConversationModuleMoreBinding
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.filetrasnfer.FileRepository
import io.mosavi.android.media_preview.select.ImageFileCompressEngine
import io.mosavi.android.media_preview.select.ImageLoaderEngine
import io.mosavi.android.media_preview.select.MeOnMediaEditInterceptListener
import io.mosavi.android.media_preview.select.SandboxPath
import io.mosavi.android.media_preview.select.UCropOption
import io.mosavi.android.media_preview.select.UiStyle
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.toolkit.camera.extensions.mimeType
import io.mosavi.android.toolkit.camera.extensions.registerCaptureLauncher
import com.hjq.toast.Toaster
import com.luck.picture.lib.basic.PictureSelector
import com.luck.picture.lib.config.SelectMimeType
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.interfaces.OnResultCallbackListener
import com.xiaojinzi.component.impl.Router

typealias OnClickListener = (type: String, content: Any) -> Unit

class ModuleMoreAdapter(
    activity: FragmentActivity,
    isGroup: Boolean,
    pubkey: String?,
    recycler: RecyclerView,
    onClickListener: OnClickListener,
) {

    private val deltaVertical = 8.dp2px()
    private val deltaHorizontal = 22.dp2px()

    private val captureLauncher =
        activity.registerCaptureLauncher { captureResult ->
            L.v("ModuleMoreAdapter captureResult: $captureResult")
            captureResult.let {
                val localMedia = LocalMedia()
                localMedia.sandboxPath = it.srcFile.path
                localMedia.mimeType = it.mimeType
                val result = listOf(localMedia)
                L.i("onResult: ${result.toJson()}")
                onClickListener.invoke(HeaderItem.CAMERA, result)
            }
        }

    private val adapter = recycler.grid(4).setup {
        addType<HeaderItem>(R.layout.recycler_item_conversation_module_more)
        onCreate {
            val binding = getBinding<RecyclerItemConversationModuleMoreBinding>()
            if (modelPosition % 4 == 0) {
                binding.root.setPadding(
                    deltaHorizontal, deltaVertical, deltaHorizontal / 2, deltaVertical
                )
            } else if (modelPosition % 4 == 3) {
                binding.root.setPadding(
                    deltaHorizontal / 2, deltaVertical, deltaHorizontal, deltaVertical
                )
            } else {
                binding.root.setPadding(
                    deltaHorizontal / 2, deltaVertical, deltaHorizontal / 2, deltaVertical
                )
            }
        }
        onBind {
            when (val m = getModel<Any>()) {
                is HeaderItem -> {
                    val binding = getBinding<RecyclerItemConversationModuleMoreBinding>()
                    binding.recyclerItemConversationModuleMore.text = getStr(m.name)
                    binding.recyclerItemConversationModuleMore.drawableTop(m.icon)
                }
            }
        }
        onClick(R.id.recycler_item_conversation_module_more) {
            when (getModel<HeaderItem>().headerType) {
                HeaderItem.ALBUM -> {
                    MessageUtil.checkChannelAnonymous(activity, pubkey) {
                        val maxSelectNum = 9
                        PictureSelector.create(activity).openGallery(SelectMimeType.ofAll())
                            .setSelectorUIStyle(UiStyle.createUiStyle())
                            .setMaxVideoSelectNum(maxSelectNum).setMaxSelectNum(maxSelectNum)
                            .isDisplayCamera(false)
                            .setSelectMaxFileSize(
                                1024 * FileRepository.getFileMaxSizeByMB().toLong()
                            )
                            .setMaxSelectNum(9)
                            .isOriginalControl(true).setCompressEngine(ImageFileCompressEngine())
                            .setImageEngine(ImageLoaderEngine()).isPageSyncAlbumCount(true)
                            .setPermissionDeniedListener(ImagePreviewManager.imagePermission())
                            .setSkipCropMimeType(*UCropOption.getNotSupportCrop())
                            .isWithSelectVideoImage(true)
                            .setEditMediaInterceptListener(
                                MeOnMediaEditInterceptListener(
                                    SandboxPath.getSandboxPath(activity), UCropOption.buildOptions()
                                )
                            ).isPreviewFullScreenMode(true).isPreviewZoomEffect(true)
                            .isPreviewImage(true).isGif(true)
                            .forResult(object : OnResultCallbackListener<LocalMedia?> {
                                override fun onResult(result: ArrayList<LocalMedia?>) {
                                    L.i("onResult: ${result.toJson()}")
                                    onClickListener.invoke(HeaderItem.ALBUM, result)
                                }

                                override fun onCancel() {
                                }
                            })
                    }

                }

                HeaderItem.CAMERA -> {
                    if (MossSDK.hasCallingRoom()) {
                        Toaster.show(R.string.video_call_toast_feature_block)
                        return@onClick
                    }
                    MessageUtil.checkChannelAnonymous(activity, pubkey) {
                        AudioPlayer.stopAudio()
                        captureLauncher.launch()
                    }
                }

                HeaderItem.CONTACT_CARD -> {
                    MessageUtil.checkChannelAnonymous(activity, pubkey) {
                        Router.with(activity).host(RouterMap.Contact.HOST)
                            .path(RouterMap.Contact.Select.PATH)
                            .putString(RouterMap.Contact.Select.Params.SOURCE_PUBKEY, pubkey)
                            .putInt(
                                RouterMap.Contact.Select.Params.TYPE,
                                RouterMap.Contact.Select.Type.SELECT_SINGLE
                            ).putString(
                                RouterMap.Contact.Select.Params.ACTION,
                                RouterMap.Contact.Select.SelectAction.CONTACT_CARD_SHARE
                            ).putString(
                                RouterMap.Contact.Select.Params.GROUP_ID,
                                if (isGroup) pubkey else null
                            ).requestCodeRandom().forwardForResult {
                                onClickListener.invoke(HeaderItem.CONTACT_CARD, it)
                            }
                    }

                }

                HeaderItem.VIDEO_CALL -> {
                    onClickListener.invoke(HeaderItem.VIDEO_CALL, "")
                }

                HeaderItem.VOICE_CALL -> {
                    onClickListener.invoke(HeaderItem.VOICE_CALL, "")
                }

                HeaderItem.FILE -> {
                    MessageUtil.checkChannelAnonymous(activity, pubkey) {
                        onClickListener.invoke(HeaderItem.FILE, "")
                    }
                }

                HeaderItem.GROUP_CALL -> {
                    onClickListener.invoke(HeaderItem.GROUP_CALL, "")
                }
            }
        }
    }

    fun models(models: List<Any>) {
        adapter.models = models
    }

    fun clear() {
        adapter.models = null
    }

    fun isClear(): Boolean {
        return adapter.models == null
    }
}