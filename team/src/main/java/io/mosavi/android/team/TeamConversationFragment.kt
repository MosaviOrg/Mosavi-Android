package io.mosavi.android.team

import android.annotation.SuppressLint
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.mosavi.android.base.fragment.BaseVMFragment
import io.mosavi.android.base.ktx.toColorIntOrNull
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.adapter.ConversationAdapter
import io.mosavi.android.home.model.DateConversationMessage
import io.mosavi.android.home.model.IConversationMessage
import io.mosavi.android.home.model.TeamConversationMessage
import io.mosavi.android.home.model.TempConversationMessage
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.team.databinding.FragmentTeamConversationBinding
import io.mosavi.android.toolkit.web.WebActivity
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

class TeamConversationFragment : BaseVMFragment<TeamVM, FragmentTeamConversationBinding>() {

    @AttrValueAutowiredAnno
    var msgId: String? = null

    private var unreadCountPair: Pair<Int, String>? = null
    private var conversationAdapter: ConversationAdapter? = null
    private var isLoadMore = false
    private var isPreLoad = false

    companion object {
        fun newInstance() = TeamConversationFragment()
    }

    override fun obtainViewModel(): TeamVM {
        return createFragmentViewModel<TeamVM>().value
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun loadData() {
        conversationRecyclerListener()
        activity?.let {
            conversationAdapter = ConversationAdapter(
                requireActivity() as AppCompatActivity,
                null,
                UserManager.getCurrentUserProfile()?.textSize ?: resources.getDimension(
                    io.mosavi.android.resource.R.dimen.font_body_large
                ),
                binding.rvTeam
            )
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            when (it.data.first) {
                                TeamVM.UPDATE_MESSAGE -> {
                                    conversationAdapter?.update(it.data.second)
                                }

                                TeamVM.DELETE_MESSAGE -> {
                                    conversationAdapter?.delete(it.data.second as List<String>)
                                }

                                TeamVM.CREATE_MESSAGE -> {
                                    conversationAdapter?.addMore(it.data.second)
                                    conversationPosition(conversationAdapter?.getRecentPosition())
                                }

                                TeamVM.REFRESH_MESSAGE -> {
                                    load(it)
                                }

                                TeamVM.LOADMORE_MESSAGE -> {
                                    load(it)
                                }

                                TeamVM.LOOP_MORE_MESSAGE -> {
                                    load(it)
                                }

                                TeamVM.ROOM_INFO -> {
                                    unreadCountPair = it.data.second[0] as Pair<Int, String>?
                                }

                                TeamVM.CREATE_POSITION_MESSAGE -> {
                                    conversationAdapter?.addByPosition(it.data.second)
                                    conversationPosition(conversationAdapter?.getRecentPosition())
                                }

                                TeamVM.LOCATED_MESSAGE -> {
                                    loadMore(true)
                                    conversationAdapter?.clearModels()
                                    conversationAdapter?.addMore(it.data.second)
                                    conversationPosition(msgId)
                                }
                            }
                        }

                        is UiState.Error -> {
                            if (binding.conversationRefresh.isRefreshing) {
                                binding.conversationRefresh.finishRefresh()
                            }
                            if (binding.conversationRefresh.isLoading) {
                                binding.conversationRefresh.finishLoadMore()
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.teamSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {}
                        is UiState.Success -> {
                            it.data.nameColor.toColorIntOrNull()?.let(binding.toolbarTitle::setTextColor)
                            binding.toolbarTitle.text = it.data.name
                        }

                        is UiState.Error -> {}
                        else -> {}
                    }
                }
            }
        }
        binding.conversationRefresh.onRefresh {
            loadMoreData()
        }
        binding.conversationRefresh.onLoadMore {
            refreshData()
        }
        loadMore(false)
        viewModel.load(this)
        binding.toolbarBack.setOnClickListener {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        binding.toolbarProfile.setOnClickListener {
            Router.with(this).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Profile.PATH)
                .putInt(
                    RouterMap.Contact.Profile.Params.TYPE,
                    RouterMap.Contact.Profile.Type.TEAM
                ).forward()
        }
        binding.flFeedback.setOnClickListener {
            Router.with(activity).host(RouterMap.My.HOST).path(RouterMap.My.Feedback.PATH).forward()
        }
        binding.flQa.setOnClickListener {
            startActivity(
                WebActivity.intent(
                    requireActivity(),
                    "${MossSDK.BASE_URL}/QA/${Language.getExportLanguage()}"
                )
            )
        }
    }

    private fun load(it: UiState.Success<Triple<Int, List<Any>, Int>>) {
        val dataList = it.data.second
        val size = dataList.size
        val models = conversationAdapter?.getModels().orEmpty()
        if (it.data.first == TeamVM.REFRESH_MESSAGE) {
            var hasData = false
            val deletedMsgAt = viewModel.deletedMsgAt ?: 0
            if (deletedMsgAt > 0) {
                val filter = dataList.filter {
                    it is DateConversationMessage || (it is TeamConversationMessage && (it.conversation.createdAt
                        ?: 0) > deletedMsgAt)
                }
                if (filter.isNotEmpty()) {
                    val filterList = filterSameTeamMessage(models, filter)
                    if (filterList.isNotEmpty()) {
                        hasData = true
                        conversationAdapter?.addMore(filter)
                    } else {
                        binding.conversationRefresh.finishRefresh() // Don't load messages from before deletion
                        binding.conversationRefresh.setEnableRefresh(false)
                    }
                } else {
                    binding.conversationRefresh.finishRefresh() // Don't load messages from before deletion
                    binding.conversationRefresh.setEnableRefresh(false)
                }
            } else {
                if (size > 0) {
                    val filterList = filterSameTeamMessage(models, dataList)
                    if (filterList.isNotEmpty()) {
                        hasData = true
                        conversationAdapter?.addMore(filterList)
                    } else {
                        binding.conversationRefresh.finishRefresh() // Don't load messages from before deletion
                        binding.conversationRefresh.setEnableRefresh(false)
                    }
                }
            }
            val totalSize = conversationAdapter?.getModelSize() ?: 0
            if (hasData && totalSize > 0) {
                val manager = (binding.rvTeam.layoutManager as LinearLayoutManager)
                manager.scrollToPosition(totalSize - 1)
            }
        } else if (it.data.first == TeamVM.LOOP_MORE_MESSAGE) {
            if (size > 0) {
                val filterList = filterSameTeamMessage(models, dataList)
                if (filterList.isNotEmpty()) {
                    conversationAdapter?.addMore(filterList)
                    val totalSize = conversationAdapter?.getModelSize() ?: 0
                    if (totalSize > 0) {
                        val manager = (binding.rvTeam.layoutManager as LinearLayoutManager)
                        manager.scrollToPosition(totalSize - 1)
                    }
                }
            }
        } else if (it.data.first == TeamVM.LOADMORE_MESSAGE) {
            val hasData = (conversationAdapter?.getModelSize() ?: 0) > 0
            val deletedMsgAt = viewModel.deletedMsgAt ?: 0
            if (deletedMsgAt > 0) {
                val filter = dataList.filter {
                    it is DateConversationMessage || (it is TeamConversationMessage && (it.conversation.createdAt
                        ?: 0) > deletedMsgAt)
                }
                if (filter.isNotEmpty()) {
                    conversationAdapter?.addMore(0, filter)
                    binding.conversationRefresh.finishRefresh()
                    val position = filter.size + (if (hasData) 0 else -1)
                    conversationPosition(position)
                } else {
                    binding.conversationRefresh.finishRefresh()
                    binding.conversationRefresh.setEnableRefresh(false)
                }
            } else {
                if (size > 0) {
                    conversationAdapter?.addMore(0, dataList)
                    binding.conversationRefresh.finishRefresh()
                    val position = dataList.size + (if (hasData) 0 else -1)
                    conversationPosition(position)
                } else {
                    binding.conversationRefresh.finishRefresh()
                    binding.conversationRefresh.setEnableRefresh(false)
                }
            }
        }
    }

    private fun filterSameTeamMessage(models: List<Any?>, dataList: List<Any>): List<Any> {
        // Collect the ids of all TeamConversationMessage items in models
        val targetIds = models
            .filterIsInstance<TeamConversationMessage>()
            .map { it.conversation.id }
            .toSet()
        // Filter dataList into a new List
        return dataList.filterNot { item ->
            item is DateConversationMessage || (item is TeamConversationMessage && item.conversation.id in targetIds)
        }
    }

    private fun conversationRecyclerListener() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.teamBottom.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                height = if (systemBars.bottom == 0) {
                    1.dp2px()
                } else {
                    systemBars.bottom
                }
            }
            insets
        }

        binding.rvTeam.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                (recyclerView.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                val firstVisibleItemPosition =
                    (recyclerView.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                binding.conversationDate.gone()
                conversationAdapter?.getModels()?.forEachIndexed { i, item ->
                    if (i == firstVisibleItemPosition && item !is DateConversationMessage) {
                        binding.conversationDate.text =
                            TimeUtils.messageDate((item as IConversationMessage).conversation.createdAt)
                        if (binding.conversationDate.text.isNotEmpty()) {
                            binding.conversationDate.visible()
                        }
                    }
                }
            }
        })
    }


    private fun conversationPosition(id: String?) {
        val position =
            conversationAdapter?.getModels()
                ?.indexOfFirst { it is IConversationMessage && it !is TempConversationMessage && it.conversation.id == id }
                ?: 0
        if (position == -1) {
            msgId = id
            viewModel.loadLocatedConversations(id)
        } else {
            conversationPosition(position)
        }
    }

    private fun conversationPosition(position: Int?) {
        position?.let {
            val manager = (binding.rvTeam.layoutManager as LinearLayoutManager)
            if (isPreLoad) {
                val p =
                    (binding.rvTeam.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                val preLoadDist =
                    (binding.rvTeam.layoutManager as LinearLayoutManager).findViewByPosition(
                        p
                    )?.top ?: 0
                manager.scrollToPositionWithOffset(it, preLoadDist.dp2px())
            } else {
                manager.scrollToPositionWithOffset(it, 0)
            }
            isPreLoad = false
        }
    }

    private fun loadMore(loadMore: Boolean) {
        isLoadMore = loadMore
        binding.conversationRefresh.setEnableLoadMore(isLoadMore)
    }

    private fun refreshData() {
        viewModel.loadRefresh()
    }

    private fun loadMoreData() {
        viewModel.loadMore()
    }


    override fun obtainViewBinding(): FragmentTeamConversationBinding {
        return FragmentTeamConversationBinding.inflate(layoutInflater)
    }
}