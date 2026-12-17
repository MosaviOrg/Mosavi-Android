package io.mosavi.android.moments.ui.moments.interactive

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.model.WsMomentsType
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.moments.model.InteractiveLikePost
import io.mosavi.android.moments.model.InteractiveReplyPost
import io.mosavi.android.moments.model.InteractiveRootPost
import io.mosavi.android.moments.model.MomentsInteractiveItem
import io.mosavi.android.moments.util.InteractiveCacheManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.MomentsInteractionRepo
import io.mosavi.android.sdk.util.fromJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class InteractiveVM : BaseVM<List<MomentsInteractiveItem>>() {

    private var indexTime: Long = 0L
    private var readTime: Long = 0L

    fun load() {
        indexTime = MossSDK.getTimestamp() * 1000 + 3600 * 1000 // Safety margin for the first request
        readTime = InteractiveCacheManager.getReadTime()
        InteractiveCacheManager.updateReadTime()
    }

    fun fetchInteractive(isAll: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val flow =
                if (isAll) MomentsInteractionRepo.instance.queryAllByPage(indexTime)
                else MomentsInteractionRepo.instance.queryNewByPage(indexTime, readTime)
            flow.catchDBException {
                _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            }.collect {
                indexTime = it?.lastOrNull()?.insertedAt ?: 0
                val items = mutableListOf<MomentsInteractiveItem>()
                it?.forEach { i ->
                    when (i.type) {
                        WsMomentsType.LIKE.type -> {
                            val rootPost = i.post?.fromJson<InteractiveRootPost>()
                            val likePost = i.likes?.fromJson<InteractiveLikePost>()
                            ContactRepo.instance.getUserMetadataWithContact(likePost?.authorPubkey)
                                ?.let { c ->
                                    likePost?.authorName = c.getShowName()
                                    likePost?.authorAvatar = c.picture ?: ""
                                }
                            val item = MomentsInteractiveItem(rootPost, null, likePost)
                            items.add(item)
                        }

                        WsMomentsType.REPLY.type -> {
                            val rootPost = i.post?.fromJson<InteractiveRootPost>()
                            val replyPost = i.reply?.fromJson<InteractiveReplyPost>()
                            ContactRepo.instance.getUserMetadataWithContact(replyPost?.authorPubkey)
                                ?.let { c ->
                                    replyPost?.authorName = c.getShowName()
                                    replyPost?.authorAvatar = c.picture ?: ""
                                }
                            ContactRepo.instance.getUserMetadataWithContact(replyPost?.replyToPubkey)
                                ?.let { c ->
                                    replyPost?.replyToName = c.getShowName()
                                    replyPost?.replyToAvatar = c.picture ?: ""
                                }
                            val item = MomentsInteractiveItem(rootPost, replyPost, null)
                            items.add(item)
                        }
                    }
                }
                _uiSharedState.emit(UiState.Success(items))
            }
        }
    }

}