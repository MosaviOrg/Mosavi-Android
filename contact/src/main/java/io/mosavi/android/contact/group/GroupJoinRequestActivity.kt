package io.mosavi.android.contact.group

import android.view.ViewGroup.LayoutParams
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.BindingAdapter
import com.drake.brv.utils.dividerSpace
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.adapter.GroupJoinRequestAdapter
import io.mosavi.android.contact.databinding.ActivityGroupJoinRequestBinding
import io.mosavi.android.contact.databinding.RecyclerItemAvatarBinding
import io.mosavi.android.contact.group.vm.GroupJoinRequestVM
import io.mosavi.android.contact.select.ApproveCheckFragment
import io.mosavi.android.contact.select.RemoveAlertFragment
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.JoinRequestData
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Group.JoinRequest.PATH)
class GroupJoinRequestActivity :
    BaseVMActivity<GroupJoinRequestVM, ActivityGroupJoinRequestBinding>() {

    @AttrValueAutowiredAnno
    var groupId: String? = null
    var selectedAdapter: BindingAdapter? = null
    var page: Int = 1

    override fun obtainViewBinding(): ActivityGroupJoinRequestBinding {
        return ActivityGroupJoinRequestBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): GroupJoinRequestVM {
        return createViewModel<GroupJoinRequestVM>().value
    }

    override fun loadData() {
        val adapter = GroupJoinRequestAdapter(this, binding.rvGroupAdmins, groupId)
        binding.groupAdminsToolbar.initToolbar(R.string.group_select_member_list_title_join_request)
        binding.groupAdminsToolbar.setBackIcon(io.mosavi.android.resource.R.drawable.ic_back_close) {
            finish()
        }
        binding.groupAdminsToolbar.setRightMenu(
            ContextCompat.getColor(
                this, io.mosavi.android.resource.R.color.friend_color3
            )
        )
        binding.groupAdminsToolbar.setRightMenu(getStr(R.string.chat_message_menu_select_all)) {
            if (binding.selectDone.isEnabled)
                adapter.selectedAll()
        }
        binding.selectDone.setOnSingleClickListener {
            ApproveCheckFragment.newInstance()
                .show(supportFragmentManager, ApproveCheckFragment.TAG)
            supportFragmentManager.setFragmentResultListener(
                ApproveCheckFragment.REQUEST_KEY, this
            ) { _, bundle ->
                if (bundle.getBoolean(RemoveAlertFragment.IS_DONE)) {
                    val addPubkeys = (adapter.adapter.models?.filterIsInstance<JoinRequestData>()
                        ?.filter { it.isSelected }
                        ?.map { it.applicantPubkey } ?: emptyList())
                    val rejectPubkeys = (adapter.adapter.models?.filterIsInstance<JoinRequestData>()
                        ?.filter { !it.isSelected }
                        ?.map { it.applicantPubkey } ?: emptyList())
                    viewModel.handleJoinRequests(groupId, addPubkeys, rejectPubkeys)
                }
            }
        }
        binding.adminsRefresh.setEnableRefresh(false)
        binding.adminsRefresh.setEnableRefresh(false)
        binding.adminsRefresh.onLoadMore {
            page += 1
            viewModel.joinRequests(groupId, page)
        }
        selectedAdapter =
            binding.selectedContactsRecycler.dividerSpace(4.dp2px()).linear(RecyclerView.HORIZONTAL)
                .setup {
                    addType<JoinRequestData>(R.layout.recycler_item_avatar)
                    onBind {
                        when (val m = getModel<Any>()) {
                            is JoinRequestData -> {
                                val userMetadata =
                                    UserMetadataRepo.instance.safeQuery(m.applicantPubkey)
                                getBinding<RecyclerItemAvatarBinding>().contactItemAvatar.avatar(
                                    userMetadata?.pubkey, userMetadata?.picture
                                )
                            }
                        }
                    }
                    onClick(R.id.contact_item_avatar) {
                        when (val m = getModel<Any>()) {
                            is JoinRequestData -> {
                                removeSelected(m)
                                adapter.unselected(m)
                            }

                        }
                    }
                }
        lifecycleScope.launch {
            viewModel.uiSharedState.collect { result ->
                when (result) {
                    is UiState.Loading -> {
                        if (page == 1)
                            showLoadingDialog()
                    }

                    is UiState.Success -> {
                        if (page == 1) {
                            dismissLoadingDialog()
                        } else {
                            if (result.data.hasMore) {
                                binding.adminsRefresh.finishLoadMore()
                            } else {
                                binding.adminsRefresh.finishLoadMoreWithNoMoreData()
                            }
                        }
                        if (result.data.list.isEmpty() && page == 1) {
                            binding.selectDone.isEnabled = false
                            binding.emptyView.visible()
                            binding.emptyView.setTip(R.string.empty_list_join_group_request)
                            binding.adminsRefresh.gone()
                        } else {
                            binding.selectDone.isEnabled = true
                        }
                        adapter.adapter.models = result.data.list
                    }

                    is UiState.Error -> {
                        if (page == 1) {
                            dismissLoadingDialog()
                        } else {
                            binding.adminsRefresh.finishLoadMore()
                        }
                        if (page == 1) {
                            binding.selectDone.isEnabled = false
                            binding.emptyView.visible()
                            binding.emptyView.setTip(R.string.empty_list_join_group_request)
                            binding.adminsRefresh.gone()
                        }
                    }

                    else -> {}
                }
            }
        }

        lifecycleScope.launch {
            viewModel.handleJoinKeyState.collect { result ->
                when (result) {
                    is UiState.Loading -> {
                        showLoadingDialog()
                    }

                    is UiState.Success -> {
                        dismissLoadingDialog()
                        page = 1
                        viewModel.joinRequests(groupId, page)
                    }

                    is UiState.Error -> {
                        dismissLoadingDialog()
                    }

                    else -> {}
                }
            }
        }
        viewModel.joinRequests(groupId, page)
    }

    fun addSelected(list: List<Any?>?) {
        selectedAdapter?.addModels(list)
    }

    fun removeSelected(remove: JoinRequestData) {
        val list = selectedAdapter?._data ?: return
        val indexOf = list.indexOf(remove)
        list.remove(remove)
        selectedAdapter?.notifyItemRemoved(indexOf)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.selectedContactsLayout.setPadding(0, 0, 0, systemBars.bottom)
        binding.selectedContactsLayout.updateLayoutParams<LayoutParams> {
            height = systemBars.bottom + 54.dp2px()
        }
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}