package io.mosavi.android.contact.group

import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.adapter.GroupMemberAdapter
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityGroupMembersBinding
import io.mosavi.android.contact.group.vm.GroupMemberVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.search.SearchActivity
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.launch

@RouterAnno(
    path = RouterMap.Contact.Group.Members.PATH,
)
class GroupMembersActivity : BaseVMActivity<GroupMemberVM, ActivityGroupMembersBinding>() {

    @AttrValueAutowiredAnno
    var groupId: String? = null

    override fun obtainViewBinding(): ActivityGroupMembersBinding {
        return ActivityGroupMembersBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): GroupMemberVM {
        return createViewModel<GroupMemberVM>().value
    }

    override fun loadData() {
        binding.groupMembersToolbar.initToolbar(R.string.group_member_list_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        val adapter = GroupMemberAdapter(
            this, groupId, binding.groupMembersRecycler
        )
        adapter.isGroup = true
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            adapter.addModels(it.data)
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        binding.groupMembersSearch.setHint(R.string.contacts_search_bar_desc)
        binding.groupMembersSearch.setOnClickListener {
            startActivity(SearchActivity.intentByGroupMembers(this, groupId))
        }
        viewModel.load(this, groupId)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.groupMembersRecycler.setPadding(0, 16.dp2px(), 0, systemBars.bottom)
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}