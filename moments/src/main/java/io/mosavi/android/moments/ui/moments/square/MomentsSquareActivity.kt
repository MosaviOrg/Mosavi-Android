package io.mosavi.android.moments.ui.moments.square

import android.graphics.drawable.LayerDrawable
import android.text.Editable
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.BindingAdapter
import com.drake.brv.listener.OnBindViewHolderListener
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.cache.MomentsCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.MomentsSquareConfig
import io.mosavi.android.base.model.MomentsSquareHeaderData
import io.mosavi.android.base.model.eventbus.DeleteMomentsLike
import io.mosavi.android.base.model.eventbus.DeleteMomentsPost
import io.mosavi.android.base.model.eventbus.DeleteMomentsReply
import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.base.model.eventbus.RequestDeleteMomentsReply
import io.mosavi.android.base.util.StatusBarUtil
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.getDimensionPixelOffsetByAttr
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.isLightTheme
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.moments.R
import io.mosavi.android.moments.adapter.MomentsAdapter
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.data.Constant.squareMomentsPostCache
import io.mosavi.android.moments.databinding.ActivityMomentsSquareBinding
import io.mosavi.android.moments.model.MomentsInteractiveHint
import io.mosavi.android.moments.model.MomentsPostData
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.ui.moments.create.CreateMomentsModeFragment
import io.mosavi.android.moments.ui.moments.interactive.InteractiveBottomSheetFragment
import io.mosavi.android.moments.ui.moments.square.MomentsSquareVM.Companion.ADD_HEADER
import io.mosavi.android.moments.ui.moments.square.MomentsSquareVM.Companion.CREATE_SQUARE
import io.mosavi.android.moments.ui.moments.square.MomentsSquareVM.Companion.LOAD_MORE_SQUARE
import io.mosavi.android.moments.ui.moments.square.MomentsSquareVM.Companion.REFRESH_SQUARE
import io.mosavi.android.moments.ui.moments.square.MomentsSquareVM.Companion.SAME_REFRESH_DATA
import io.mosavi.android.moments.ui.moments.square.MomentsSquareVM.Companion.UPDATE_SQUARE
import io.mosavi.android.moments.util.MomentsDraftManager
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.moments.widget.MomentsHeader
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.MomentsSettingReq
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.toolkit.keyboard.hideSoftInput
import io.mosavi.android.toolkit.keyboard.showSoftInput
import com.hjq.toast.Toaster
import com.scwang.smart.refresh.layout.constant.RefreshState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

@RouterAnno(
    path = RouterMap.Moments.Square.PATH, interceptorNames = [RouterCheckInterceptor.MOMENTS_SQUARE]
)
class MomentsSquareActivity : BaseVMActivity<MomentsSquareVM, ActivityMomentsSquareBinding>() {

    @AttrValueAutowiredAnno
    var source: String? = null //Null means the Moments square; a value means a personal Moments page

    lateinit var user: User
    private var momentsAdapter: MomentsAdapter? = null
    private var momentsSquareHeaderData: MomentsSquareHeaderData? = null
    var momentsInteractiveHint: MomentsInteractiveHint? = null
    private var cursor: String? = null
    private var isCanLoadMore = true
    private var isLoading = false
    private var paddingTop = 0

    private val momentsBgResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            when (result.resultCode) {
                RESULT_OK -> {
                    result.data?.getStringExtra(AvatarPreviewActivity.ARGS_URL)?.let {
                        // Optimistically update the header first; roll back to the original image if the submit fails
                        val oldUrl = momentsSquareHeaderData?.momentsBackgroundUrl
                        momentsSquareHeaderData?.let { setting ->
                            setting.momentsBackgroundUrl = FileCacheManager.getLocalPath(it) ?: it
                            momentsAdapter?.addHeader(setting)
                        }
                        showLoadingDialog()
                        viewModel.updateMomentsSettings(
                            MomentsSettingReq(momentsBackgroundUrl = it),
                            oldUrl
                        )
                    }
                }
            }
        }

    override fun obtainViewBinding() = ActivityMomentsSquareBinding.inflate(layoutInflater)

    override fun obtainViewModel(): MomentsSquareVM {
        return createViewModel<MomentsSquareVM>().value
    }

    override fun loadData() {
        binding.momentsRefresh.setRefreshHeader(MomentsHeader(this, null, 0))
        UserManager.getCurrentUserProfile()?.let {
            user = it
        } ?: run {
            finish()
        }
        initView()
        binding.rvMoments.setItemViewCacheSize(30)
        momentsAdapter = MomentsAdapter(binding.rvMoments, this, user, momentsBgResult)
        momentsAdapter?.let { adapter ->
            binding.momentsRefresh.setEnableLoadMore(true)
            binding.momentsRefresh.setEnableRefresh(true)
            binding.momentsRefresh.onRefresh {
                if (!this@MomentsSquareActivity.isLoading) {
                    isCanLoadMore = true
                    fetchMomentsSquare(true)
                }
            }
            binding.momentsRefresh.onLoadMore {
                if (!this@MomentsSquareActivity.isLoading) {
                    if (isCanLoadMore) {
                        fetchMomentsSquare(false)
                    } else {
                        binding.momentsRefresh.finishLoadMore()
                    }
                }
            }
            addPreload()
        }
        lifecycleScope.launch { //Call the delete comment API
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                CoroutineEventBus.subscribe(RequestDeleteMomentsReply::class).collect { event ->
                    viewModel.deleteMomentsPostInteractions(
                        event.postId, event.authorPubkey, event.interactionId, false
                    )
                }
            }
        }
        lifecycleScope.launch { //Delete post
            CoroutineEventBus.subscribe(DeleteMomentsPost::class).collect { event ->
                momentsAdapter?.deletePost(event.postId, source)
            }
        }
        lifecycleScope.launch { //Delete comment
            CoroutineEventBus.subscribe(DeleteMomentsReply::class).collect { event ->
                momentsAdapter?.deleteReply(event.postId, event.replyId)
            }
        }
        lifecycleScope.launch { //Remove like
            CoroutineEventBus.subscribe(DeleteMomentsLike::class).collect { event ->
                momentsAdapter?.deleteLike(event.postId, event.authorPubkey, event.likeId)
            }
        }
        lifecycleScope.launch { //New post
            CoroutineEventBus.subscribe(MomentsPostData::class).collect { event ->
                val postData = MomentsUtils.convertSquarePostData(event)
                if (postData.isNotEmpty()) {
                    momentsAdapter?.addPost(postData)
                }
            }
        }
        lifecycleScope.launch { //New comment
            CoroutineEventBus.subscribe(MomentsRealReplyData::class).collect { event ->
                dismissLoadingDialog()
                event.authorName = TextUtils.getMomentsName(event.authorName)
                event.replyToName = TextUtils.getMomentsName(event.replyToName)
                momentsAdapter?.addReply(
                    MomentsUtils.getRealReplyContent(
                        event,
                        io.mosavi.android.sdk.model.getStr(R.string.moments_detail_page_title)
                    )
                )
            }
        }
        lifecycleScope.launch { //New like
            CoroutineEventBus.subscribe(MomentsRealLikeData::class).collect { event ->
                momentsAdapter?.addLike(event)
            }
        }

        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(MomentsUnread::class).collect { event ->
                if (source == null) {
                    if (event.unread > 0) {
                        val contact = UserMetadataRepo.instance.safeQuery(event.pubkey)
                        momentsInteractiveHint =
                            MomentsInteractiveHint(contact?.picture, event.unread)
                        if (!momentsAdapter?.getAllData().isNullOrEmpty()) //The page already has data
                            momentsAdapter?.addInteractiveHint(momentsInteractiveHint!!)
                    } else {
                        momentsAdapter?.removeInteractiveHint(null)
                    }
                }
            }
        }

        lifecycleScope.launch { //Moments settings submit result
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.momentsSettingResult.collect { result ->
                    dismissLoadingDialog()
                    if (!result.isSuccess) {
                        result.rollbackBgUrl?.let { restoreMomentsBackground(it) }
                        Toaster.show(R.string.toast_network_error)
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect { result ->
                    when (result) {
                        is UiState.Loading -> {
                            isLoading = true
                        }

                        is UiState.Success -> {
                            binding.llSquareError.gone()
                            dismissLoadingDialog()
                            when (result.data.first) {
                                ADD_HEADER -> {
                                    val list = result.data.second
                                    if (list.isNotEmpty()) {
                                        val header = list.first()
                                        if (header is MomentsSquareHeaderData) {
                                            momentsSquareHeaderData = header
                                            momentsAdapter?.addHeader(header)
                                        }
                                    }
                                }

                                REFRESH_SQUARE -> {
                                    if (source == null) {
                                        if (Constant.unread.newPostPubkey != null) {
                                            Constant.unread.newPostPubkey = null
                                            CoroutineEventBus.tryPostSticky(Constant.unread)
                                        }
                                    }
                                    if (result.data.third == 0) { //Already all data
                                        isCanLoadMore = false
                                        binding.momentsRefresh.finishLoadMoreWithNoMoreData()
                                    } else { //More data available
                                        binding.momentsRefresh.finishRefresh()
                                    }
                                    momentsAdapter?.resetData(result.data.second)
                                    momentsInteractiveHint?.let { hintData ->
                                        momentsAdapter?.addInteractiveHint(hintData)
                                    } ?: run {
                                        momentsAdapter?.removeInteractiveHint(this@MomentsSquareActivity)
                                    }
                                    val lastOrNull =
                                        result.data.second.lastOrNull { item -> item is MomentsUserData }
                                    if (lastOrNull != null && lastOrNull is MomentsUserData) {
                                        cursor = lastOrNull.postId
                                    }
                                }

                                LOAD_MORE_SQUARE -> {
                                    if (result.data.third == 0) { //No more data
                                        isCanLoadMore = false
                                        binding.momentsRefresh.finishLoadMoreWithNoMoreData()
                                    } else {
                                        binding.momentsRefresh.finishLoadMore()
                                    }
                                    momentsAdapter?.addData(result.data.second, source == null) {
                                        binding.momentsRefresh.finishLoadMoreWithNoMoreData()
                                    }
                                    val lastOrNull =
                                        result.data.second.lastOrNull { item -> item is MomentsUserData }
                                    if (lastOrNull != null && lastOrNull is MomentsUserData) {
                                        cursor = lastOrNull.postId
                                    }
                                }

                                CREATE_SQUARE -> {
                                    val list = result.data.second
                                    if (list.isNotEmpty()) {
                                        momentsAdapter?.addPost(list)
                                    }
                                }

                                UPDATE_SQUARE -> {
                                    val list = result.data.second
                                    if (list.isNotEmpty()) {
                                        val first = list.first()
                                        if (first is String) {
                                            momentsAdapter?.updateSendingPost(first)
                                        }
                                    }
                                }

                                SAME_REFRESH_DATA -> {
                                    binding.momentsRefresh.finishRefresh()
                                }
                            }
                            isLoading = false
                        }

                        is UiState.Error -> {
                            if (momentsAdapter?.getAllData().isNullOrEmpty()) {
                                binding.llSquareError.visible()
                            }
                            finishSquareLoading()
                            dismissLoadingDialog()
                            isLoading = false
                            binding.momentsRefresh.finishRefresh()
                            binding.momentsRefresh.finishLoadMore()
                        }

                        else -> {}
                    }
                }
            }
        }

        if (source == null) {
            val configCache = MomentsCache.getSquareConfigCache()
            momentsSquareHeaderData = configCache?.headerData
            MomentsCache.getSquarePageCache { cacheList ->
                if (!cacheList.isNullOrEmpty()) {
                    cursor = configCache?.squareCursorCache
                    if (MomentsUtils.isInSquareCacheDuration(
                            System.currentTimeMillis(), MomentsCache.leaveSquareTime
                        )
                    ) {
                        momentsAdapter?.loadPageCacheData(
                            cacheList,
                            configCache?.leaveSquareFirstVisiblePosition,
                            true
                        )
                        viewModel.load(this, source, false)
                    } else {
                        momentsAdapter?.loadPageCacheData(
                            cacheList,
                            configCache?.leaveSquareFirstVisiblePosition,
                            false
                        )
                        viewModel.load(this, source, true)
                    }
                    addDefaultHeader()
                } else {
                    addDefaultHeader()
                    viewModel.load(this, source, true)
                }
            }
        } else {
            addDefaultHeader()
            viewModel.load(this, source, true)
        }
    }

    private fun addDefaultHeader() {
        //Add the default background image
        momentsAdapter?.addHeader(
            momentsSquareHeaderData ?: MomentsSquareHeaderData(
                user.pubkey, 0, false, "", null, null
            )
        )
    }

    private fun fetchMomentsSquare(isRefresh: Boolean) {
        if (!NetworkUtils.checkNetworkConnected()) {
            Toaster.show(R.string.toast_network_error)
            if (isRefresh) {
                binding.momentsRefresh.finishRefresh()
            } else {
                binding.momentsRefresh.finishLoadMore()
            }
            return
        }
        if (source.isNullOrEmpty()) {
            viewModel.fetchMomentsSquare(this, false, isRefresh, if (isRefresh) null else cursor)
        } else {
            viewModel.fetchTargetUserMomentsSquare(
                this, false, source ?: "", isRefresh, if (isRefresh) null else cursor
            )
        }
    }

    fun deleteMomentsPost(postId: String) {
        viewModel.deleteMomentsPost(postId)
    }

    fun deleteLikes(
        postId: String, authorPubkey: String, interactionId: String
    ) { //Remove like
        viewModel.deleteMomentsPostInteractions(postId, authorPubkey, interactionId, true)
    }

    fun addLiked(postId: String) { //Add like
        viewModel.interactionsMomentsPost(this, postId, Event.Kind.MOSS_MOMENTS_LIKE)
    }

    private fun addReply() {
        if (!NetworkUtils.checkNetworkConnected()) {
            Toaster.show(R.string.toast_network_error)
            return
        }
        val content = binding.etMoments.text.toString()
        if (content.isBlank()) {
            return
        } else {
            val len = content.trimEnd().encodeToByteArray().size
            if (len > Constant.REPLY_CONTENT_LIMIT) {
                Toaster.show(R.string.moments_feed_post_comment_too_long_toast)
                return
            }
            showLoadingDialog()
            viewModel.interactionsMomentsPost(
                this,
                replyPostID ?: "",
                Event.Kind.MOSS_MOMENTS_REPLY,
                content,
                replyID,
                replyPubkey
            )
        }
        replyID = null
        replyPubkey = null
        binding.etMoments.setText("")
        binding.etMoments.setHint(io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_main_comment_hint))
        hideSoftInput()
    }


    private var commentItemView: View? = null
    private var replyPostID: String? = null
    private var replyID: String? = null
    private var replyPubkey: String? = null
    fun showCommentInput(
        clickView: View?,
        postId: String,
        replyId: String? = null,
        pubkey: String? = null,
        authorName: String? = null,
    ) {
        replyPostID = postId
        replyID = replyId
        replyPubkey = pubkey
        commentItemView = clickView
        if (!authorName.isNullOrEmpty()) {
            binding.etMoments.setHint(
                "${io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_comment_reply_verb)}${authorName}:"
            )
        } else {
            binding.etMoments.setHint(io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_main_comment_hint))
        }
        binding.etMoments.showSoftInput(window)
    }

    private fun commentInput(isHideCommentSend: Boolean) {
        binding.commentsSend.setOnSingleClickListener {
            addReply()
        }
        if (isHideCommentSend) {
            binding.commentsSend.gone()
            binding.etMoments.setRawInputType(InputType.TYPE_CLASS_TEXT)
            binding.etMoments.imeOptions = EditorInfo.IME_ACTION_SEND
            binding.etMoments.setOnEditorActionListener { v, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    addReply()
                    true
                } else {
                    false
                }
            }
        } else {
            binding.commentsSend.visible()
            binding.etMoments.imeOptions = EditorInfo.IME_ACTION_DONE
            binding.etMoments.setOnEditorActionListener { v, actionId, event ->
                val cursorPosition = v.selectionStart
                val content = v.text as? Editable
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (cursorPosition == content?.length) {
                        // Cursor at the end
                        content.append("\n")
                    } else {
                        // Cursor in the middle
                        content?.insert(cursorPosition, "\n")
                    }
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun addPreload() {
        val preloadIndex = 20
        val onBindViewHolderListener = object : OnBindViewHolderListener {
            override fun onBindViewHolder(
                rv: RecyclerView,
                adapter: BindingAdapter,
                holder: BindingAdapter.BindingViewHolder,
                position: Int,
            ) {
                if (rv.scrollState != RecyclerView.SCROLL_STATE_IDLE && (adapter.itemCount - position < preloadIndex)) {
                    if (binding.momentsRefresh.state == RefreshState.None) {
                        if (isCanLoadMore && !isLoading) {
                            fetchMomentsSquare(false)
                        }
                    }
                }
            }
        }
        binding.rvMoments.postDelayed({
            try {
                momentsAdapter?.addOnBindViewHolders(onBindViewHolderListener)
            } catch (e: Exception) {
                L.e(e)
            }
        }, 200)
    }

    var totalDy = 0
    var initialized = false
    private fun initView() {
        val bg = ContextCompat.getDrawable(this, R.drawable.moments_square_bg)
        if (bg is LayerDrawable) {
            val bgLayer = bg.mutate() as LayerDrawable
            bgLayer.findDrawableByLayerId(R.id.top_clip).level = 5000 // 50%
            binding.rootMomentsSquare.background = bgLayer
        }
        val actionbarSize = getDimensionPixelOffsetByAttr(android.R.attr.actionBarSize)
        val headerImageHeight = 325.dp2px()
        binding.rvMoments.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (recyclerView.computeVerticalScrollOffset() == 0) { //Reset to 0 when scrolled to the top
                    totalDy = 0
                } else {
                    if (!initialized) {
                        // On first entry, get the current total vertical offset to handle showing cached content
                        totalDy = recyclerView.computeVerticalScrollOffset()
                        initialized = true
                    } else {
                        totalDy += dy
                    }
                }
                val height = (headerImageHeight - actionbarSize - paddingTop).toFloat()
                binding.tvMomentsTitle.isVisible = totalDy >= height
                val backIcon: Int
                val cameraIcon: Int
                val interactiveIcon: Int
                if (totalDy < height) {
                    backIcon = R.drawable.icon_moments_back_white
                    cameraIcon = R.drawable.icon_moments_camera_white
                    interactiveIcon = io.mosavi.android.resource.R.drawable.ic_menu_more_white
                } else {
                    if (isLightTheme()) {
                        backIcon = R.drawable.icon_moments_back_black
                        cameraIcon = R.drawable.icon_moments_camera_black
                        interactiveIcon =
                            io.mosavi.android.resource.R.drawable.ic_menu_more_black
                    } else {
                        backIcon = R.drawable.icon_moments_back_white
                        cameraIcon = R.drawable.icon_moments_camera_white
                        interactiveIcon =
                            io.mosavi.android.resource.R.drawable.ic_menu_more_white
                    }
                }
                binding.ivMomentsBack.setImageResource(backIcon)
                binding.ivMomentsCamera.setImageResource(cameraIcon)
                binding.ivMomentsInteractive.setImageResource(interactiveIcon)

                val alpha = ((totalDy - height) / actionbarSize).coerceIn(0f, 1f)
                StatusBarUtil.setLightStatus(this@MomentsSquareActivity, alpha == 0f)
                val originalColor = ContextCompat.getColor(
                    this@MomentsSquareActivity,
                    io.mosavi.android.resource.R.color.bg_color_page
                )
                val newColor = ColorUtils.setAlphaComponent(originalColor, (alpha * 255).toInt())
                binding.momentsListToolbar.setBackgroundColor(newColor)
            }
        })
        binding.rvMoments.addOnChildAttachStateChangeListener(object :
            RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                val tag = view.tag
                if (tag != null && tag is Long) {
                    momentsAdapter?.updatePostTime(view)
                }
            }

            override fun onChildViewDetachedFromWindow(view: View) {}
        })
        try {
            MomentsUtils.addKeyboardListener(binding.root.rootView, {
                binding.flMomentsInput.visible()
            }, { progress ->
                binding.flMomentsInput.translationY = progress
            }, { bottom ->
                if (bottom > 0) {
                    commentItemView?.let { view ->
                        MomentsUtils.scrollItemBottomAboveKeyboard(
                            binding.rvMoments,
                            view,
                            bottom + binding.flMomentsInput.height,
                            true
                        )
                    }
                } else {
                    binding.flMomentsInput.invisible()
                    MomentsUtils.resetBottomPadding(binding.rvMoments)
                }
            })
        } catch (e: Exception) {
            L.e(e)
        }
        binding.ivMomentsBack.setOnSingleClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.ivMomentsCamera.setOnSingleClickListener {
            val draft = MomentsDraftManager.getCurrentDraft()
            if (draft == null) {
                val fragment = CreateMomentsModeFragment.newInstance()
                fragment.show(
                    supportFragmentManager, CreateMomentsModeFragment.TAG
                )
            } else {
                Router.with(this).host(RouterMap.Moments.HOST).path(RouterMap.Moments.Create.PATH)
                    .forward()
            }
        }
        binding.ivMomentsInteractive.setOnSingleClickListener {
            val fragment = InteractiveBottomSheetFragment.newInstance()
            fragment.show(supportFragmentManager, InteractiveBottomSheetFragment.TAG)
        }
        commentInput(user.isSendButtonVisible == false)
        binding.tvMomentsTitle.updateLayoutParams {
            binding.tvMomentsTitle.setPadding(
                if (binding.ivMomentsInteractive.isVisible) actionbarSize else 0,
                0,
                actionbarSize,
                0
            )
        }
        if (source.isNullOrEmpty()) {
            binding.ivMomentsCamera.visible()
            binding.ivMomentsInteractive.gone()
        } else {
            if (source == user.pubkey) {
                binding.ivMomentsCamera.visible()
                binding.ivMomentsInteractive.visible()
            } else {
                binding.ivMomentsCamera.invisible()
                binding.ivMomentsInteractive.invisible()
            }
        }
        val draft = Constant.squareMomentsDraft.get(source ?: "square")
        if (!draft.isNullOrEmpty()) {
            binding.etMoments.setText(draft)
        }
        // Register the back event callback
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val content = binding.etMoments.text
                if (!content.isNullOrEmpty()) {
                    Constant.squareMomentsDraft.put(source ?: "square", content.toString())
                } else {
                    if (Constant.squareMomentsDraft.containsKey(source ?: "square")) {
                        Constant.squareMomentsDraft.remove(source ?: "square")
                    }
                }
                squareMomentsPostCache.clear()
                if (source == null) { //Only the Moments square has a 3-minute cache
                    val layoutManager = binding.rvMoments.layoutManager as? LinearLayoutManager
                    MomentsCache.writeSquareConfigCache(
                        MomentsSquareConfig(
                            momentsSquareHeaderData,
                            cursor,
                            layoutManager?.findFirstVisibleItemPosition()
                                ?: RecyclerView.NO_POSITION
                        ),System.currentTimeMillis()
                    )
                    momentsAdapter?.getAllData()?.let { list ->
                        MomentsCache.writeSquarePageCache(list)
                    }
                }
                finish()
            }
        })
    }

    /**
     * When submitting the background image fails, revert the header to the original image; since it is the same header object, what is written to the 3-minute cache on leaving is restored too.
     */
    private fun restoreMomentsBackground(url: String) {
        momentsSquareHeaderData?.let {
            it.momentsBackgroundUrl = url
            momentsAdapter?.addHeader(it)
        }
    }

    fun clearInteractiveHint() {
        momentsInteractiveHint = null
    }

    fun showSquareLoading() {
        momentsAdapter?.getMomentsHeader { loadingView ->
            loadingView?.visible()
        }
    }

    fun startSquareLoading() {
        momentsAdapter?.getMomentsHeader { loadingView ->
            loadingView?.progress = 1f
            loadingView?.playAnimation()
            loadingView?.visible()
        }
    }

    fun finishSquareLoading() {
        momentsAdapter?.getMomentsHeader { loadingView ->
            loadingView?.cancelAnimation()
            loadingView?.progress = 1f
            loadingView?.invisible()
        }
    }

    override fun getIgnoreHideInputView() = arrayListOf<View>(binding.commentsSend)

    override fun getEdge(systemBars: Insets): Insets {
        paddingTop = systemBars.top
        binding.momentsListToolbar.updateLayoutParams {
            height += systemBars.top
            binding.momentsListToolbar.setPadding(0, systemBars.top, 0, 0)
        }
        return Insets.of(systemBars.left, 0, systemBars.right, 0)
    }
}
