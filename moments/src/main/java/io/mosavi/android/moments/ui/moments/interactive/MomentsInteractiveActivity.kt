package io.mosavi.android.moments.ui.moments.interactive

import android.content.Context
import android.content.Intent
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.moments.R
import io.mosavi.android.moments.adapter.InteractiveAdapter
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.databinding.ActivityMomentsInteractivityBinding
import io.mosavi.android.moments.model.InteractiveMoreItem
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class MomentsInteractiveActivity :
    BaseVMActivity<InteractiveVM, ActivityMomentsInteractivityBinding>() {

    @AttrValueAutowiredAnno
    var isAll = false

    companion object {

        fun intentByAllInteractive(context: Context): Intent {
            return Intents.Builder().setClass(context, MomentsInteractiveActivity::class.java)
                .add("isAll", true).toIntent()
        }

        fun intentByInteractive(context: Context): Intent {
            return Intents.Builder().setClass(context, MomentsInteractiveActivity::class.java)
                .toIntent()
        }

    }

    override fun obtainViewModel(): InteractiveVM {
        return createViewModel<InteractiveVM>().value
    }

    override fun obtainViewBinding(): ActivityMomentsInteractivityBinding {
        return ActivityMomentsInteractivityBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        Constant.unread = MomentsUnread(0)
        CoroutineEventBus.tryPostSticky(Constant.unread)
        binding.momentsInteractiveToolbar.initToolbar(if (isAll) R.string.moments_interactions_list_all_view_title else R.string.moments_interactions_list_unread_view_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        val adapter = InteractiveAdapter(binding.momentsInteractiveRecycler)
        binding.momentsInteractiveRefresh.setEnableRefresh(false)
        binding.momentsInteractiveRefresh.setEnableLoadMore(true)
        binding.momentsInteractiveRefresh.onLoadMore {
            viewModel.fetchInteractive(isAll)
        }
        viewModel.load()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect { it ->
                    when (it) {
                        is UiState.Loading -> {

                        }

                        is UiState.Success -> {
                            val items = mutableListOf<Any>()
                            items.addAll(it.data)
                            if (it.data.size == ConversationRepo.DEFAULT_PAGE_SIZE) {
                                binding.momentsInteractiveRefresh.finishLoadMore()
                            } else {
                                if (!isAll) {
                                    items.add(InteractiveMoreItem(R.string.moments_interactions_list_all_view_title))
                                }
                                binding.momentsInteractiveRefresh.finishLoadMoreWithNoMoreData()
                            }
                            adapter.addData(items)
                        }

                        is UiState.Default -> {

                        }

                        is UiState.Error -> {
                            binding.momentsInteractiveRefresh.finishLoadMore()
                        }
                    }
                }
            }
        }
        viewModel.fetchInteractive(isAll)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.momentsInteractiveRecycler.setPadding(0, 0, 0, systemBars.bottom)
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}