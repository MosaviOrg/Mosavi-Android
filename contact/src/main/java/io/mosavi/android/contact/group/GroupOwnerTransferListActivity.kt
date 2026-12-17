package io.mosavi.android.contact.group

import android.content.Context
import android.content.Intent
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.brv.BindingAdapter
import com.drake.brv.utils.divider
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.model.eventbus.GroupOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityGroupOwnerTransferListBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactEmptyBinding
import io.mosavi.android.contact.databinding.RecyclerItemGroupOwnerTransferBinding
import io.mosavi.android.contact.group.vm.GroupOwnerTransferListVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.GroupNoticeItem
import io.mosavi.android.sdk.model.res.GroupOwnerTransferStatus
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

class GroupOwnerTransferListActivity :
    BaseVMActivity<GroupOwnerTransferListVM, ActivityGroupOwnerTransferListBinding>() {

    private val OPTION_MENU_DELETE = 1
    private val OPTION_MENU_NOTICE_ID = "notice_id"

    private val refreshResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            when (result.resultCode) {
                RESULT_OK -> {
                    viewModel.loadData()
                }
            }
        }

    private val adapter: BindingAdapter by lazy {
        binding.groupOwnerTransferRecycler
            .linear()
            .divider(io.mosavi.android.resource.R.drawable.bg_home_divider)
            .setup {
                addType<GroupNoticeItem>(R.layout.recycler_item_group_owner_transfer)
                addType<EmptyItem>(R.layout.recycler_item_contact_empty)
                onBind {
                    when (val m = getModel<Any>()) {
                        is EmptyItem -> {
                            val binding = getBinding<RecyclerItemContactEmptyBinding>()
                            binding.recyclerItemEmpty.setData(
                                io.mosavi.android.resource.R.drawable.ic_empty_content,
                                m.content
                            )
                        }

                        is GroupNoticeItem -> {
                            val binding = getBinding<RecyclerItemGroupOwnerTransferBinding>()
                            binding.groupOwnerTransferItemName.text = m.content.groupName
                            binding.groupOwnerTransferItemAvatar.avatarGroup(m.content.picture)
                            binding.groupOwnerTransferItemHint.text = m.content.hint
                            binding.groupOwnerTransferItemTime.text =
                                TimeUtils.getYYYYMMDDHHmmssByMs(m.content.createdAt)
                            binding.groupOwnerTransferItemStatus.text = m.content.statusTxt
                            val sc = when (GroupOwnerTransferStatus.getStatus(m.content.status)) {
                                GroupOwnerTransferStatus.PENDING -> io.mosavi.android.resource.R.color.brand_color
                                GroupOwnerTransferStatus.EXPIRED -> io.mosavi.android.resource.R.color.error_6
                                GroupOwnerTransferStatus.ACCEPTED -> io.mosavi.android.resource.R.color.brand_color
                                GroupOwnerTransferStatus.REJECTED -> io.mosavi.android.resource.R.color.error_6
                                GroupOwnerTransferStatus.CANCELED -> io.mosavi.android.resource.R.color.error_6
                                null -> io.mosavi.android.resource.R.color.error_6
                            }
                            binding.groupOwnerTransferItemStatus.setTextColor(getColor(sc))
                        }
                    }
                }
                onCreate {
                    when (itemViewType) {
                        R.layout.recycler_item_group_owner_transfer -> {
                            val binding = getBinding<RecyclerItemGroupOwnerTransferBinding>()
                            binding.root.isLongClickable = true
                            binding.root.setOnCreateContextMenuListener { menu, _, _ ->
                                menu.add(
                                    1,
                                    OPTION_MENU_DELETE,
                                    1,
                                    R.string.universal_delete
                                ).intent = Intent().putExtra(
                                    OPTION_MENU_NOTICE_ID,
                                    getModel<GroupNoticeItem>().noticeId
                                )
                            }
                        }
                    }
                }
                onClick(R.id.group_owner_transfer_item) {
                    when (val m = getModel<Any>()) {
                        is GroupNoticeItem -> {
                            val expiredAt = m.content.expiredAt ?: 0
                            if (m.content.status == GroupOwnerTransferStatus.PENDING.status && (System.currentTimeMillis() > expiredAt) && expiredAt != 0L) {
                                conversation(m)
                                m.content.status = GroupOwnerTransferStatus.EXPIRED.status
                                val mpk = UserManager.getCurrentUserProfile()?.pubkey
                                viewModel.convertNotices(mpk, m)
                                notifyItemChanged(bindingAdapterPosition)
                            } else if (m.content.status == GroupOwnerTransferStatus.PENDING.status) {
                                refreshResult.launch(
                                    GroupOwnerTransferActivity.intent(
                                        this@GroupOwnerTransferListActivity, m.content,
                                    )
                                )
                            } else {
                                conversation(m)
                            }
                        }
                    }
                }
            }
    }

    private fun conversation(m: GroupNoticeItem) {
        val room =
            ConversationRoomRepo.instance.safeQuery(m.content.groupId)
        val gm = GroupMemberRepo.instance.getNotLeft(
            m.content.groupId,
            UserManager.getCurrentUserProfile()?.pubkey ?: ""
        )
        if (room?.chatting == true || gm != null) {
            Router.with(this@GroupOwnerTransferListActivity)
                .host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putString(
                    RouterMap.Conversation.Detail.Params.PUBKEY,
                    m.content.groupId
                ).putInt(
                    RouterMap.Conversation.Detail.Params.TYPE,
                    RouterMap.Conversation.Detail.Type.GROUP
                ).forward()
        } else {
            Toaster.show(R.string.universal_group_chat_not_member_toast)
        }
    }

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, GroupOwnerTransferListActivity::class.java)
                .toIntent()
        }
    }

    override fun obtainViewModel(): GroupOwnerTransferListVM {
        return createViewModel<GroupOwnerTransferListVM>().value
    }

    override fun obtainViewBinding(): ActivityGroupOwnerTransferListBinding {
        return ActivityGroupOwnerTransferListBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        binding.groupOwnerTransferToolbar.initToolbar(R.string.contacts_tab_group_notices_menu) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.groupOwnerTransferToolbar.setRightMenu(getStr(R.string.contacts_tab_group_notices_clear_btn)) {
            val f = AlertDialogFragment.newInstance(
                null,
                R.string.contacts_tab_group_notices_clear_all_confirm_popup_content,
                R.string.universal_cancel_button,
                R.string.universal_ok_button
            )
            f.show(supportFragmentManager, AlertDialogFragment.TAG)

        }
        supportFragmentManager.setFragmentResultListener(
            AlertDialogFragment.REQUEST_KEY, this
        ) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                viewModel.deleteGroupNotice(null)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            if (it.data.isEmpty()) {
                                adapter.models =
                                    mutableListOf(EmptyItem(R.string.contacts_tab_group_notices_page_empty_text))
                            } else {
                                adapter.models = it.data
                            }
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                            adapter.models =
                                mutableListOf<Any>(EmptyItem(R.string.contacts_tab_group_notices_page_empty_text))
                        }

                        else -> {}
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiDeleteSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            if (it.data == null) {
                                adapter.models =
                                    mutableListOf(EmptyItem(R.string.contacts_tab_group_notices_page_empty_text))
                            } else {
                                val olds = adapter.models?.toMutableList()
                                olds?.removeIf { i -> i is GroupNoticeItem && i.noticeId == it.data }
                                adapter.models = olds
                            }
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.loadData()
        registerForContextMenu(binding.groupOwnerTransferRecycler)
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(GroupOwnerTransferEvent::class).collect { event ->
                viewModel.loadData()
            }
        }
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            OPTION_MENU_DELETE -> {
                item.intent?.getStringExtra(OPTION_MENU_NOTICE_ID)?.let {
                    viewModel.deleteGroupNotice(it)
                }
            }
        }
        return true
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}