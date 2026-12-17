package io.mosavi.android.moments.ui.moments.square

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.DeleteMomentsLike
import io.mosavi.android.base.model.eventbus.DeleteMomentsPost
import io.mosavi.android.base.model.eventbus.DeleteMomentsReply
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.moments.R
import io.mosavi.android.moments.data.MomentsRepository
import io.mosavi.android.moments.manager.PublishMomentsManager
import io.mosavi.android.moments.model.MomentsDivider
import io.mosavi.android.moments.model.MomentsNoData
import io.mosavi.android.moments.model.MomentsPostData
import io.mosavi.android.moments.model.MomentsPostStateData
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsSendingPostData
import io.mosavi.android.moments.model.MomentsSquareData
import io.mosavi.android.moments.model.MomentsSquareEmptyData
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.HttpCacheType
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import io.mosavi.android.sdk.model.req.FeedDirection
import io.mosavi.android.sdk.model.req.MomentsFeedReq
import io.mosavi.android.sdk.model.req.MomentsSettingReq
import io.mosavi.android.sdk.model.res.ResultSource
import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.repo.normal.callback.task.TasksOperateCallback
import io.mosavi.android.sdk.util.MoshiUtil
import com.hjq.toast.Toaster
import com.tencent.wcdb.winq.Order
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class MomentsSquareVM : BaseVM<Triple<Int, ArrayList<Any>, Int>>() {
    companion object {
        const val REFRESH_SQUARE = 1
        const val LOAD_MORE_SQUARE = 2
        const val CREATE_SQUARE = 3
        const val UPDATE_SQUARE = 4
        const val DELETE_SQUARE = 5
        const val ADD_HEADER = 6
        const val SAME_REFRESH_DATA = 7
    }

    fun load(activity: MomentsSquareActivity, source: String?, isFetchData: Boolean) {
        MossDBObservable.addObservable(
            activity, TasksRepo.instance, object : TasksOperateCallback {
                override fun onCreate(data: Tasks) {
                    viewModelScope.launch {
                        _uiSharedState.emit(
                            UiState.Success(
                                Triple(
                                    CREATE_SQUARE,
                                    convertTasksToSquareData(
                                        listOf(data)
                                    ),
                                    0
                                )
                            )
                        )
                    }
                }

                override fun onUpdate(data: Tasks) {
                    if (data.type == TaskType.MOMENTS_POST.type) {
                        viewModelScope.launch {
                            _uiSharedState.emit(
                                UiState.Success(
                                    Triple(UPDATE_SQUARE, arrayListOf(data.uuid ?: ""), 0)
                                )
                            )
                        }
                    }
                }

                override fun onDelete(data: Tasks) {
                    if (data.type == TaskType.MOMENTS_POST.type) {
                        // Sent successfully, refresh the list
                        viewModelScope.launch {
                            CoroutineEventBus.tryPost(DeleteMomentsPost(data.uuid ?: ""))
                        }
                    }
                }
            })
        if (source.isNullOrEmpty()) {
            if (isFetchData) {
                activity.startSquareLoading()
                fetchMomentsSquare(activity, isFirst = true, isRefresh = true, cursor = null)
            }
        } else {
            activity.startSquareLoading()
            fetchTargetUserMomentsSquare(activity, true, source, true, null)
        }
    }

    fun interactionsMomentsPost(
        activity: MomentsSquareActivity,
        postId: String,
        kind: Int,
        replyContent: String? = null,
        replyId: String? = null,
        replyPubkey: String? = null,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            MomentsUtils.createMomentsReq(postId, kind, replyContent, replyId, replyPubkey)
                ?.let { req ->
                    if (kind == Event.Kind.MOSS_MOMENTS_LIKE) {
                        UserManager.getCurrentUserProfile()?.let { user ->
                            val likeData = MomentsRealLikeData(
                                req.event.id,
                                user.pubkey,
                                user.getShowName(),
                                user.picture,
                                req.event.createdAt,
                            ).apply {
                                this.postId = postId
                            }
                            CoroutineEventBus.tryPost(likeData)
                        }
                    }
                    MomentsRepository.interactionsMomentsPost(postId, replyId ?: "", req)
                        .catchApiHttpException {
                            if (kind == Event.Kind.MOSS_MOMENTS_REPLY) {
                                activity.dismissLoadingDialog()
                                Toaster.show(R.string.moments_detail_comment_not_sent)
                            } else {
                                Toaster.show(R.string.moments_detail_like_not_sent)
                            }
                        }.collect {
                            if (kind == Event.Kind.MOSS_MOMENTS_REPLY) {
                                Toaster.show(io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_comment_sent_toast))
                            }
                            CoroutineEventBus.tryPost(
                                MomentsUtils.convertInteractionsData(it).first()
                            )
                        }
                }
        }
    }

    fun deleteMomentsPost(postId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            PublishMomentsManager.deleteMomentsPost(postId, {}, {
                Toaster.show(R.string.toast_network_error)
            })
        }
    }

    fun deleteMomentsPostInteractions(
        postId: String,
        authorPubkey: String,
        interactionId: String,
        isLike: Boolean
    ) {
        if (isLike) {
            CoroutineEventBus.tryPost(
                DeleteMomentsLike(postId, authorPubkey, interactionId)
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            MomentsRepository.deleteMomentsPostInteractions(interactionId)
                .catchApiHttpException {
                    Toaster.show(R.string.toast_network_error)
                }
                .collect {
                    if (isLike) {
                        CoroutineEventBus.tryPost(
                            DeleteMomentsLike(postId, authorPubkey, interactionId)
                        )
                    } else {
                        CoroutineEventBus.tryPost(
                            DeleteMomentsReply(postId, authorPubkey, interactionId)
                        )
                    }
                }
        }
    }

    private var previousCursor: String? = null
    fun fetchMomentsSquare(
        activity: MomentsSquareActivity,
        isFirst: Boolean,
        isRefresh: Boolean,
        cursor: String?,
        direction: String = FeedDirection.NEXT.direction,
    ) {
        if (cursor != null && previousCursor == cursor) {
            return
        }
        previousCursor = cursor
        viewModelScope.launch(Dispatchers.IO) {
            if (direction == FeedDirection.NEXT.direction) {
                _uiSharedState.emit(UiState.Loading())
                val fetchStartTime = System.currentTimeMillis()
                MomentsRepository.fetchMomentsList(
                    MomentsFeedReq(cursor = cursor, if (cursor == null) null else direction),
                    null
                ).catchApiHttpException {
                    previousCursor = null
                    Toaster.show(R.string.toast_network_error)
                    _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
                }.collect {
                    val interval = MomentsUtils.calcFirstSquareAnimTime(
                        fetchStartTime, System.currentTimeMillis()
                    )
                    if (isFirst && it.source == ResultSource.NETWORK) {
                        if (interval > 0) {//First entry and the time difference is less than interval
                            delay(interval)
                        }
                        activity.finishSquareLoading()
                    }
                    val taskList = ArrayList<Any>()
                    if (isRefresh) { //Check the square for posts being sent or failed
                        val tasks =
                            TasksRepo.instance.queryAll(TaskType.MOMENTS_POST, Order.Desc)
                        if (!tasks.isNullOrEmpty()) { //There are posts being sent or failed
                            taskList.addAll(convertTasksToSquareData(tasks))
                        }
                    }
                    _uiSharedState.emit(
                        UiState.Success(
                            Triple(
                                if (isRefresh) REFRESH_SQUARE else LOAD_MORE_SQUARE,
                                convertSquareData(it.data, isRefresh, taskList, true),
                                it.data.postList?.size ?: 0
                            )
                        )
                    )
                }
            }
        }
    }

    fun fetchTargetUserMomentsSquare(
        activity: MomentsSquareActivity,
        isFirst: Boolean,
        targetPubkey: String,
        isRefresh: Boolean,
        cursor: String?,
        direction: String = FeedDirection.NEXT.direction,
    ) {
        if (cursor != null && previousCursor == cursor) {
            return
        }
        previousCursor = cursor
        viewModelScope.launch(Dispatchers.IO) {
            if (direction == FeedDirection.NEXT.direction) {
                _uiSharedState.emit(UiState.Loading())
                val fetchStartTime = System.currentTimeMillis()
                val cache = if (isRefresh) {
                    HttpCacheType.NORMAL.type
                } else null
                MomentsRepository.fetchTargetUserMomentsList(
                    MomentsFeedReq(
                        cursor = cursor,
                        if (cursor == null) null else direction,
                        targetPubkey = targetPubkey
                    ), cache
                ).catchApiHttpException {
                    Toaster.show(R.string.toast_network_error)
                    _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
                }.collect {
                    val interval = MomentsUtils.calcFirstSquareAnimTime(
                        fetchStartTime, System.currentTimeMillis()
                    )
                    if (isFirst && it.source == ResultSource.NETWORK) {
                        if (interval > 0) {//First entry and the time difference is less than interval
                            delay(interval)
                        }
                        activity.finishSquareLoading()
                    }
                    val result = ArrayList<Any>()
                    if (isRefresh && targetPubkey == UserManager.getCurrentUserProfile()?.pubkey) { //Check my Moments for posts being sent or failed
                        val tasks =
                            TasksRepo.instance.queryAll(TaskType.MOMENTS_POST, Order.Desc)
                        if (!tasks.isNullOrEmpty()) { //There are posts being sent or failed
                            result.addAll(convertTasksToSquareData(tasks))
                        }
                    }
                    _uiSharedState.emit(
                        UiState.Success(
                            Triple(
                                if (isRefresh) REFRESH_SQUARE else LOAD_MORE_SQUARE,
                                convertSquareData(it.data, isRefresh, result, false),
                                it.data.postList?.size ?: 0
                            )
                        )
                    )
                }
            }
        }
    }

    /**
     * Moments settings submit result (one-off event).
     *
     * @property rollbackBgUrl the background image before submitting, used by the page to roll back the header on failure; null means no rollback needed
     */
    data class MomentsSettingResult(val isSuccess: Boolean, val rollbackBgUrl: String?)

    private val _momentsSettingResult = MutableSharedFlow<MomentsSettingResult>(extraBufferCapacity = 1)
    val momentsSettingResult: SharedFlow<MomentsSettingResult> = _momentsSettingResult

    /**
     * Submits Moments settings; the result is sent to the page via momentsSettingResult, which dismisses loading, shows hints, and rolls back.
     *
     * @param rollbackBgUrl the background image before submitting, used to roll back the header on failure; null means no rollback needed
     */
    fun updateMomentsSettings(req: MomentsSettingReq, rollbackBgUrl: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            MomentsRepository.updateMomentsSettings(req)
                .catchApiHttpException {
                    _momentsSettingResult.emit(MomentsSettingResult(false, rollbackBgUrl))
                }.collect {
                    _momentsSettingResult.emit(MomentsSettingResult(true, rollbackBgUrl))
                }
        }
    }

    private suspend fun convertSquareData(
        data: MomentsSquareData,
        isRefresh: Boolean,
        taskList: ArrayList<Any>? = null,
        isSquare: Boolean
    ): ArrayList<Any> {
        val result = ArrayList<Any>()
        if (isRefresh) { //Add the header
            data.momentsUserSetting?.let { momentsUserSetting ->
                val contactInfo =
                    ContactRepo.instance.getUserMetadataWithContact(momentsUserSetting.pubkey)
                if (momentsUserSetting.momentsBackgroundUrl.isNotEmpty()) {
                    val localPath =
                        FileCacheManager.getLocalPath(momentsUserSetting.momentsBackgroundUrl)
                    if (!localPath.isNullOrEmpty()) {
                        momentsUserSetting.momentsBackgroundUrl = localPath
                    }
                }
                momentsUserSetting.avatar = contactInfo?.picture
                momentsUserSetting.name = contactInfo?.getShowName()
                _uiSharedState.emit(
                    UiState.Success(
                        Triple(
                            ADD_HEADER,
                            arrayListOf(momentsUserSetting),
                            0
                        )
                    )
                )
            }
        }

        if (data.postList.isNullOrEmpty() && taskList.isNullOrEmpty()) {
            if (isRefresh) {
                val currentUser = UserManager.getCurrentUserProfile()
                result.add(MomentsDivider("", 54))
                val emptyContent = if (isSquare) { //Moments square
                    getStr(R.string.moments_no_friends_posts_empty_state)
                } else {
                    if (data.momentsUserSetting?.pubkey == currentUser?.pubkey) { //Your own Moments
                        getStr(R.string.moments_my_empty_try_first_moment)
                    } else {
                        ""
                    }
                }
                if (emptyContent.isNotEmpty())
                    result.add(MomentsSquareEmptyData(emptyContent))
                else
                    result.add(MomentsNoData(emptyContent))
            } else {
                result.add(MomentsNoData(""))
            }
        } else {
            if (isRefresh) {
                result.add(MomentsDivider("", 40))
            }
            if (!taskList.isNullOrEmpty())
                result.addAll(taskList)
            data.postList?.forEach { post ->
                result.addAll(MomentsUtils.convertSquarePostData(post))
            }
        }
        return result
    }

    private suspend fun convertTasksToSquareData(
        tasks: List<Tasks>
    ): ArrayList<Any> {
        val result = ArrayList<Any>()
        tasks.forEach { task ->
            if (task.type == TaskType.MOMENTS_POST.type) {
                // Sending, add new data
                task.params?.let { params ->
                    MoshiUtil.fromJson<CreateMomentsReq>(params)?.let { req ->
                        val content = req.event.content
                        MoshiUtil.fromJson<MomentsSendingPostData>(content)?.let {
                            val postData = MomentsPostData(
                                req.event.pubkey,
                                it.content,
                                it.mediaList,
                                null,
                                0,
                                null,
                                0,
                                task.createdAt
                            ).apply { postId = req.event.id }
                            val list = convertSquareData(
                                MomentsSquareData(null, arrayListOf(postData)), false, null, false
                            )
                            list.add(
                                list.size - 1,
                                MomentsPostStateData(req.event.id, task.status),
                            )
                            result.addAll(list)
                        }
                    }
                }
            }
        }
        return result
    }
}