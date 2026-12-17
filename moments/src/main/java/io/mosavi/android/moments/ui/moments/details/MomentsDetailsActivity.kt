package io.mosavi.android.moments.ui.moments.details

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.text.Editable
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.DeleteMomentsLike
import io.mosavi.android.base.model.eventbus.DeleteMomentsPost
import io.mosavi.android.base.model.eventbus.DeleteMomentsReply
import io.mosavi.android.base.model.eventbus.RequestDeleteMomentsReply
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.moments.R
import io.mosavi.android.moments.adapter.MomentsDetailsAdapter
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.databinding.ActivityMomentsDetailsBinding
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.ui.moments.details.MomentsDetailsVM.Companion.DETAIL_ERROR_CODE
import io.mosavi.android.moments.ui.moments.details.MomentsDetailsVM.Companion.LOAD_MORE_DETAILS
import io.mosavi.android.moments.ui.moments.details.MomentsDetailsVM.Companion.REFRESH_DETAILS
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.moments.widget.MomentsMoreWindow
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.toolkit.keyboard.hideSoftInput
import io.mosavi.android.toolkit.keyboard.showSoftInput
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class MomentsDetailsActivity : BaseVMActivity<MomentsDetailsVM, ActivityMomentsDetailsBinding>() {

    @AttrValueAutowiredAnno
    var postId: String? = null //Must not be empty
    lateinit var user: User
    private var momentsAdapter: MomentsDetailsAdapter? = null
    private var cursor = ""

    companion object {
        private const val REPORT_REQUEST_KEY = "moments_report_request_key"

        fun intent(context: Context, postId: String): Intent {
            return Intents.Builder().setClass(context, MomentsDetailsActivity::class.java)
                .add("postId", postId)
                .toIntent()
        }
    }

    override fun obtainViewBinding() = ActivityMomentsDetailsBinding.inflate(layoutInflater)

    override fun obtainViewModel(): MomentsDetailsVM {
        return createViewModel<MomentsDetailsVM>().value
    }

    override fun loadData() {
        if (postId.isNullOrEmpty()) {
            finish()
            return
        }
        replyPostID = postId
        UserManager.getCurrentUserProfile()?.let {
            user = it
            initView()
            lifecycleScope.launch {
                CoroutineEventBus.subscribe(DeleteMomentsPost::class).collect { event ->
                    if (event.postId == postId) {
                        binding.llDetailsError.visible()
                    }
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    CoroutineEventBus.subscribe(RequestDeleteMomentsReply::class).collect { event ->
                        if (event.postId == postId) {
                            //Delete comment
                            viewModel.deleteMomentsPostInteractions(
                                event.postId,
                                event.authorPubkey,
                                event.interactionId,
                                false
                            )
                        }
                    }
                }
            }
            lifecycleScope.launch {
                CoroutineEventBus.subscribe(DeleteMomentsReply::class).collect { event ->
                    if (event.postId == postId) {
                        momentsAdapter?.deleteReply(event.postId, event.replyId)
                    }
                }
            }
            lifecycleScope.launch {
                CoroutineEventBus.subscribe(DeleteMomentsLike::class).collect { event ->
                    if (event.postId == postId) {
                        momentsAdapter?.deleteLike(event.postId, event.authorPubkey, event.likeId)
                    }
                }
            }
            lifecycleScope.launch {
                CoroutineEventBus.subscribe(MomentsRealReplyData::class).collect { event ->
                    if (event.postId == postId) {
                        dismissLoadingDialog()
                        momentsAdapter?.addReply(event)
                    }
                }
            }
            lifecycleScope.launch {
                CoroutineEventBus.subscribe(MomentsRealLikeData::class).collect { event ->
                    if (event.postId == postId) {
                        momentsAdapter?.addLike(event)
                    }
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.uiSharedState.collect { result ->
                        when (result) {
                            is UiState.Loading -> {
                                showLoadingDialog()
                            }

                            is UiState.Success -> {
                                binding.ivDetailsPlaceholder.gone()
                                dismissLoadingDialog()
                                when (result.data.first) {
                                    REFRESH_DETAILS -> {
                                        momentsAdapter?.resetData(result.data.second)
                                        updateMoreMenu(result.data.second)
                                        val replies =
                                            result.data.second.filterIsInstance<MomentsRealReplyData>()
                                        if (replies.isNotEmpty())
                                            cursor = replies.last().replyId
                                        if (!result.data.third) {
                                            binding.momentsDetailsRefresh.setNoMoreData(true)
                                        } else {
                                            binding.momentsDetailsRefresh.setNoMoreData(false)
                                        }
                                        binding.momentsDetailsRefresh.finishRefresh()
                                    }

                                    LOAD_MORE_DETAILS -> {
                                        val replies =
                                            result.data.second.filterIsInstance<MomentsRealReplyData>()
                                        if (replies.isNotEmpty())
                                            cursor = replies.last().replyId
                                        momentsAdapter?.addData(replies)
                                        if (result.data.third) {
                                            binding.momentsDetailsRefresh.finishLoadMore()
                                        } else {
                                            binding.momentsDetailsRefresh.finishLoadMoreWithNoMoreData()
                                        }
                                    }
                                }
                            }

                            is UiState.Error -> {
                                if (result.e.code == DETAIL_ERROR_CODE) { //Details API error
                                    binding.llDetailsError.visible()
                                } else if (result.e.code == -1 ||
                                    result.e.code == io.mosavi.android.sdk.model.ApiError.NETWORK_TIMEOUT_ERROR
                                ) {
                                    //Timeouts are now split from -1 into their own code (BaseRepository); still shown as a network error here
                                    binding.tvDetailsError.text =
                                        io.mosavi.android.sdk.model.getStr(R.string.toast_network_error)
                                    binding.llDetailsError.visible()
                                }
                                dismissLoadingDialog()
                                binding.momentsDetailsRefresh.finishLoadMore()
                            }

                            else -> {}
                        }
                    }
                }
            }
            binding.rvMoments.setItemViewCacheSize(30)
            momentsAdapter = MomentsDetailsAdapter(binding.rvMoments, this, user)
            momentsAdapter?.let { adapter ->
                binding.momentsDetailsRefresh.setEnableRefresh(false)
                binding.momentsDetailsRefresh.setEnableLoadMore(true)
                binding.momentsDetailsRefresh.onLoadMore {
                    if (cursor.isNotEmpty()) {
                        viewModel.requestMomentsReplies(postId ?: "", cursor)
                    } else {
                        binding.momentsDetailsRefresh.finishLoadMoreWithNoMoreData()
                    }
                }
            }
            if (Constant.squareMomentsPostCache.isNotEmpty() && Constant.squareMomentsPostCache.any { it is MomentsUserData && it.postId == postId }) {
                binding.ivDetailsPlaceholder.gone()
                momentsAdapter?.resetData(Constant.squareMomentsPostCache) //Load the square page cache
                updateMoreMenu(Constant.squareMomentsPostCache)
            } else {
                Constant.squareMomentsPostCache.clear()
            }
            viewModel.load(postId)
        } ?: run {
            finish()
        }
    }

    /** Shows the three-dot menu on the right of the toolbar for posts not published by you */
    private fun updateMoreMenu(data: List<*>) {
        val authorPubkey = data.filterIsInstance<MomentsUserData>()
            .firstOrNull { it.postId == postId }?.pubkey ?: return
        if (authorPubkey == user.pubkey) return
        binding.momentsDetailsToolbar.setRightMenu(
            io.mosavi.android.resource.R.drawable.ic_menu_more
        ) { anchor ->
            MomentsMoreWindow(this) {
                showReportDialog()
            }.show(anchor)
        }
    }

    private fun showReportDialog() {
        supportFragmentManager.setFragmentResultListener(REPORT_REQUEST_KEY, this) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                if (!NetworkUtils.checkNetworkConnected()) {
                    Toaster.show(R.string.toast_network_error)
                    return@setFragmentResultListener
                }
                postId?.let { viewModel.submitSpamReport(it) }
            }
        }
        AlertDialogFragment.newInstance(
            null,
            R.string.post_report_confirm_desc,
            R.string.service_general_back_btn,
            R.string.report_button,
            io.mosavi.android.resource.R.color.error_6,
            true,
            REPORT_REQUEST_KEY
        ).show(supportFragmentManager, AlertDialogFragment.TAG)
    }

    fun deleteMomentsPost(postId: String) {
        viewModel.deleteMomentsPost(postId)
    }

    fun deleteLiked(authorPubkey: String, interactionId: String) { //Remove like
        viewModel.deleteMomentsPostInteractions(postId ?: "", authorPubkey, interactionId, true)
    }

    fun addLiked(postId: String) {
        if (!NetworkUtils.checkNetworkConnected()) {
            Toaster.show(R.string.toast_network_error)
            return
        }
        viewModel.interactionsMomentsPost(this, postId, Event.Kind.MOSS_MOMENTS_LIKE)
    }

    private fun addReply() {
        if (!NetworkUtils.checkNetworkConnected()) {
            Toaster.show(R.string.toast_network_error)
            return
        }
        val content = binding.etDetailsMoments.text.toString()
        if (content.isBlank()) {
            return
        } else {
            val len = content.trimEnd().encodeToByteArray().size
            if (len > Constant.REPLY_CONTENT_LIMIT) {
                Toaster.show(R.string.moments_feed_post_comment_too_long_toast)
                return
            }
            viewModel.interactionsMomentsPost(
                this,
                replyPostID ?: "",
                Event.Kind.MOSS_MOMENTS_REPLY,
                content,
                replyID, replyPubkey
            )
        }
        replyID = null
        replyPubkey = null
        binding.etDetailsMoments.setText("")
        binding.etDetailsMoments.setHint(io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_main_comment_hint))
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
            binding.etDetailsMoments.setHint(
                "${io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_comment_reply_verb)}" +
                        "${TextUtils.getMomentsName(authorName)}:"
            )
        } else {
            binding.etDetailsMoments.setHint(io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_main_comment_hint))
        }
        binding.etDetailsMoments.showSoftInput(window)
    }

    private fun initView() {
        binding.momentsDetailsToolbar.setTitleColor(io.mosavi.android.resource.R.color.text_color_secondary)
        binding.momentsDetailsToolbar.initToolbar(io.mosavi.android.sdk.model.getStr(R.string.moments_detail_page_title)) {
            finish()
        }
        try {
            MomentsUtils.addKeyboardListener(
                binding.root, {
                    binding.flDetailsBottom.gone()
                },
                { progress ->
                    binding.flMomentsDetailsInput.translationY = progress
                },
                { bottom ->
                    if (bottom > 0) {
                        handleKeyboardHeight(bottom + binding.flMomentsDetailsInput.height + 12.dp2px())
                    } else {
                        binding.flDetailsBottom.visible()
                        binding.rvMoments.translationY = 0f
                        MomentsUtils.resetBottomPadding(binding.rvMoments)
                    }
                })
        } catch (e: Exception) {
            L.e(e)
        }
        commentInput(user.isSendButtonVisible == false)
    }

    private fun handleKeyboardHeight(imeBottom: Int) {
        if (imeBottom > 0) {
            val rect = Rect()
            binding.rvMoments.getGlobalVisibleRect(rect)
            val screenHeight = binding.rvMoments.rootView.height
            val recyclerBottom = rect.bottom
            val keyboardTop = screenHeight - imeBottom
            if (recyclerBottom > keyboardTop) {
                // Obscured, move the RecyclerView
                binding.rvMoments.translationY = (keyboardTop - recyclerBottom).toFloat()
                momentsAdapter?.smoothToLast()
            } else {
                // Already above the keyboard, nothing to do
                binding.rvMoments.translationY = 0f
            }
        }
    }

    private fun commentInput(isHideCommentSend: Boolean) {
        binding.commentsSend.setOnSingleClickListener {
            addReply()
        }
        if (isHideCommentSend) {
            binding.commentsSend.gone()
            binding.etDetailsMoments.setRawInputType(InputType.TYPE_CLASS_TEXT)
            binding.etDetailsMoments.imeOptions = EditorInfo.IME_ACTION_SEND
            binding.etDetailsMoments.setOnEditorActionListener { v, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    addReply()
                    true
                } else {
                    false
                }
            }
        } else {
            binding.commentsSend.visible()
            binding.etDetailsMoments.imeOptions = EditorInfo.IME_ACTION_DONE
            binding.etDetailsMoments.setOnEditorActionListener { v, actionId, event ->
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

    override fun getIgnoreHideInputView() = arrayListOf<View>(binding.commentsSend)

    private var isFirst = true
    override fun getEdge(systemBars: Insets): Insets {
        if (isFirst) {
            isFirst = false
            val params = binding.flDetailsBottom.layoutParams
            params.height = systemBars.bottom
            binding.flDetailsBottom.layoutParams = params
        }
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}
