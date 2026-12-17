package io.mosavi.android.home

import android.animation.ObjectAnimator
import android.graphics.Color
import android.os.Bundle
import android.view.MenuItem
import android.view.animation.LinearInterpolator
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.fragment.BaseLazyVMFragment
import io.mosavi.android.base.manager.LoginMessageHistoryTask
import io.mosavi.android.base.manager.RelayHistorySync2Manager
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.HomeHistorySyncStatus
import io.mosavi.android.base.model.eventbus.HomeTitleStatus
import io.mosavi.android.base.model.eventbus.SubscribeStatus
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.adapter.HomeAdapter
import io.mosavi.android.home.databinding.FragmentHomeBinding
import io.mosavi.android.home.model.HomeScroll
import io.mosavi.android.home.vm.HomeVM
import io.mosavi.android.home.widget.HomeAddWindow
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch


class HomeFragment : BaseLazyVMFragment<HomeVM, FragmentHomeBinding>() {

    companion object {

        const val OPTION_MENU_READ = 1
        const val OPTION_MENU_HIDE = 2
        const val OPTION_MENU_DELETE = 3
        const val OPTION_MENU_ROOM_ID = "option_menu_room_id"

        fun newInstance(
            insets: IntArray? = null
        ): HomeFragment {
            return HomeFragment().apply {
                arguments = Bundle().apply { putIntArray("insets", insets) }
            }
        }
    }

    @AttrValueAutowiredAnno
    var insets: IntArray? = null
    private var unreadCount = 0
    private var adapter: HomeAdapter? = null
    private var retryJob: Job? = null
    private var rotationAnimator: ObjectAnimator? = null

    override fun obtainViewBinding(): FragmentHomeBinding {
        val b = FragmentHomeBinding.inflate(layoutInflater)
        insets = arguments?.getIntArray("insets")
        insets?.let {
            b.root.setPadding(0, it[1], 0, 0)
        }
        return b
    }

    override fun obtainViewModel(): HomeVM {
        return createFragmentViewModel<HomeVM>().value
    }

    override fun loadData() {
        showLoginMessagesState(LoginMessageHistoryTask.getState())
        viewModel.load(this)
        activity?.let {
            adapter = HomeAdapter(it, binding.conversationListRecycler)
        }
        initToolbar()
        setupStickyFooterVisibilityOnScroll()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            adapter?.addAll(it.data)
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiUnreadCountState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            unreadCount = it.data
                            updateTitle()
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        FirebaseManager.register()
        registerForContextMenu(binding.conversationListRecycler)
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(HomeTitleStatus::class).collect { event ->
                RelaySubscribeManager.loadStatus = event.status
                updateTitle(event.status)
            }
        }
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(HomeScroll::class).collect { event ->
                onScrollToConversationRoom(viewModel.getCurrentUnreadRoomId())
            }
        }
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(HomeHistorySyncStatus::class).collect { event ->
                showLoginMessagesState(event.status.name)
            }
        }
    }

    private fun showLoginMessagesState(state: String) {
        lifecycleScope.launch(Dispatchers.Main) {
            when (state) {
                SubscribeStatus.PENDING.name -> {
                    if (rotationAnimator == null) {
                        rotationAnimator = ObjectAnimator.ofFloat(
                            binding.conversationListLoginMessageStateLoading, "rotation", 0f, 360f
                        )
                        rotationAnimator?.duration = 1000
                        rotationAnimator?.repeatCount = ObjectAnimator.INFINITE
                        rotationAnimator?.interpolator = LinearInterpolator()
                    }
                    rotationAnimator?.start()
                    binding.conversationListLoginMessageStateClose.gone()
                    binding.conversationListLoginMessageStateLayout.visible()
                    binding.conversationListLoginMessageStateLoading.visible()
                    binding.conversationListLoginMessageStateLayout.setBackgroundColor(Color.TRANSPARENT)
                    binding.conversationListLoginMessageStateLoading.setImageResource(io.mosavi.android.resource.R.drawable.ic_loading_spinner)
                    binding.conversationListLoginMessageState.setTextColor(
                        binding.conversationListLoginMessageState.resources.getColor(
                            io.mosavi.android.resource.R.color.text_color_primary
                        )
                    )
                    binding.conversationListLoginMessageState.setText(R.string.chats_syncing_history_banner_tip)
                    binding.conversationListLoginMessageStateLayout.setOnClickListener(null)
                    binding.conversationListLoginMessageState.setPadding(0, 0, 20.dp2px(), 0)
                }

                SubscribeStatus.SUCCESS.name -> {
                    rotationAnimator?.cancel()
                    binding.conversationListLoginMessageStateLayout.gone()
                    binding.conversationListLoginMessageStateLayout.setOnClickListener(null)
                }

                SubscribeStatus.FAILED.name -> {
                    rotationAnimator?.cancel()
                    binding.conversationListLoginMessageStateClose.visible()
                    binding.conversationListLoginMessageStateLayout.visible()
                    binding.conversationListLoginMessageStateLoading.visible()
                    binding.conversationListLoginMessageStateLoading.setImageResource(io.mosavi.android.resource.R.drawable.ic_retry)
                    binding.conversationListLoginMessageState.setTextColor(
                        binding.conversationListLoginMessageState.resources.getColor(
                            io.mosavi.android.resource.R.color.error_1
                        )
                    )
                    binding.conversationListLoginMessageStateLayout.setBackgroundColor(
                        binding.conversationListLoginMessageStateLayout.resources.getColor(
                            io.mosavi.android.resource.R.color.error_5
                        )
                    )
                    binding.conversationListLoginMessageState.setPadding(0, 0, 0, 0)
                    binding.conversationListLoginMessageState.setText(R.string.chats_syncing_history_failed_retry_banner_tip)
                    binding.conversationListLoginMessageStateLayout.setOnSingleClickListener {
                        UserManager.getCurrentUserProfile()?.let { u ->
                            RelayHistorySync2Manager.retryFetchLoginData(u)
                        }
                    }
                    binding.conversationListLoginMessageStateClose.setOnSingleClickListener {
                        val f = AlertDialogFragment.newInstance(
                            null,
                            R.string.chats_syncing_history_close_retry_popup_content,
                            io.mosavi.android.base.R.string.universal_cancel_button,
                            R.string.universal_ok_button
                        )
                        f.show(childFragmentManager, AlertDialogFragment.TAG)
                        activity?.supportFragmentManager?.let { sf ->
                            f.show(sf, AlertDialogFragment.TAG)
                            sf.setFragmentResultListener(
                                AlertDialogFragment.REQUEST_KEY, this@HomeFragment
                            ) { _, bundle ->
                                if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                                    val u = UserManager.getCurrentUserProfile()
                                        ?: return@setFragmentResultListener
                                    LoginMessageHistoryTask.updateState(SubscribeStatus.SUCCESS, u)
                                }
                            }
                        }
                    }
                }

                else -> {
                    binding.conversationListLoginMessageStateLayout.gone()
                }
            }
        }
    }

    private fun setupStickyFooterVisibilityOnScroll() {
        binding.textStickyHolder.setOnClickListener {
            adapter?.toggleStickyState()
        }

        binding.conversationListRecycler.addOnScrollListener(object :
            RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val lastVisibleVisibleItemPosition = layoutManager.findLastVisibleItemPosition()
                val lastCompletelyVisibleItemPosition =
                    layoutManager.findLastCompletelyVisibleItemPosition()
                val view =
                    layoutManager.findViewByPosition(lastCompletelyVisibleItemPosition) ?: return

                val isLastCompletelyVisibleItemSticky = (view.id == R.id.recycler_item_home_sticky)

                var expandedStickyPosition = adapter?.expandedStickyPosition ?: 0
                if (isLastCompletelyVisibleItemSticky) {
                    expandedStickyPosition = lastCompletelyVisibleItemPosition
                }

                // Show the sticky footer when collapsed/expanded and the last visible item position is at or before the sticky item
                if (adapter?.isStickyCollapse == false && lastVisibleVisibleItemPosition <= expandedStickyPosition) {
                    // Post in case the RecyclerView is updating its data right now
                    binding.textStickyHolder.post {
                        if (!binding.textStickyHolder.isVisible) {
                            binding.textStickyHolder.visible()
                        }
                    }
                } else {
                    if (binding.textStickyHolder.isVisible) {
                        binding.textStickyHolder.gone()
                    }
                }
            }
        })

    }

    private fun updateTitle(loadStatus: SubscribeStatus) {
        activity?.runOnUiThread {
            when (loadStatus) {
                SubscribeStatus.PENDING -> {
                    updateTitle()
                }

                SubscribeStatus.SUCCESS -> {
                    updateTitle()
                }

                SubscribeStatus.FAILED -> {
                    updateTitle()
                    if (binding.conversationListLoginMessageStateLayout.isVisible) {
                        LoginMessageHistoryTask.updateState(SubscribeStatus.FAILED)
                        showLoginMessagesState(SubscribeStatus.FAILED.name)
                    }
                }
            }
        }
    }

    private fun initToolbar() {
        binding.conversationListToolbar.initToolbar(true, R.string.app_name_android)
        binding.conversationListToolbar.hideDivider()
        binding.conversationListToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_contact_add) {
            val window = activity?.let { act ->
                HomeAddWindow(act)
            }
            window?.show(it)
        }
    }

    private fun updateTitle() {
        if (!isAdded) return
        L.i("updateTitle loadStatus ${RelaySubscribeManager.loadStatus?.name}")
        if (RelaySubscribeManager.loadStatus == SubscribeStatus.PENDING) {
            if (LoginMessageHistoryTask.getState() == SubscribeStatus.FAILED.name) {
                binding.conversationListToolbar.setTitle(R.string.app_name_android)
            } else {
                binding.conversationListToolbar.setTitle(R.string.chats_status_loading)
            }
        } else if (RelaySubscribeManager.loadStatus == SubscribeStatus.SUCCESS) {
            if (unreadCount > 0) {
                L.d("unreadCount $unreadCount")
                val mark = if (unreadCount > 999) "999+" else unreadCount
                binding.conversationListToolbar.setTitle("${getStr(R.string.app_name_android)} ($mark)")
            } else {
                binding.conversationListToolbar.setTitle(R.string.app_name_android)
            }
        } else {
            binding.conversationListToolbar.setTitle(R.string.chats_status_disconnected)
        }
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            OPTION_MENU_READ -> {
                item.intent?.getStringExtra(OPTION_MENU_ROOM_ID)?.let { roomId ->
                    if (item.title == getStr(R.string.chats_item_slides_read)) {
                        viewModel.read(roomId)
                    } else {
                        viewModel.unread(roomId)
                    }
                }
            }

            OPTION_MENU_HIDE -> {
                item.intent?.getStringExtra(OPTION_MENU_ROOM_ID)?.let {
                    viewModel.hide(it)
                    viewModel.updateRoomExtraInfo(it, isHide = true)
                }
            }

            OPTION_MENU_DELETE -> {
                item.intent?.getStringExtra(OPTION_MENU_ROOM_ID)?.let {
                    viewModel.hide(it)
                    viewModel.delete(it)
                    viewModel.updateRoomExtraInfo(it, isHide = true, isDelete = true)
                }
            }
        }
        return true
    }

    fun onScrollToConversationRoom(roomId: String?) {
        adapter?.scrollTopItem(roomId)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rotationAnimator?.cancel()
    }

}