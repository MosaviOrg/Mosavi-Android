package io.mosavi.android.contact.select

import android.os.Bundle
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.brv.BindingAdapter
import io.mosavi.android.base.fragment.BaseVMFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.contact.OnSelectUsersListener
import io.mosavi.android.contact.adapter.ContactAdapter
import io.mosavi.android.contact.databinding.FragmentSelectSearchContactBinding
import io.mosavi.android.contact.select.vm.SelectContactSearchVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.SelectContactItem
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.toolkit.keyboard.hideSoftInput
import io.mosavi.android.toolkit.keyboard.showSoftInput
import kotlinx.coroutines.launch

class SelectSearchContactFragment :
    BaseVMFragment<SelectContactSearchVM, FragmentSelectSearchContactBinding>() {

    var groupId: String? = null

    var selectedPubkeys = arrayOf<String>()

    var blockedPubkeys = arrayOf<String>()

    var selectedRooms: ArrayList<SelectConversationRoomItem>? = null

    var selectedUsers: ArrayList<SelectContactItem>? = null

    var selectUsersListener: OnSelectUsersListener? = null

    var action: String? = null

    private var adapter: BindingAdapter? = null

    override fun obtainViewModel(): SelectContactSearchVM {
        return createFragmentViewModel<SelectContactSearchVM>().value
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().window?.run {
            val contentView = findViewById<View>(android.R.id.content)
            ViewCompat.setOnApplyWindowInsetsListener(contentView) { v, insets ->
                val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                val navBarHeight = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
                if (imeHeight > 0) {
                    // Soft keyboard shown
                    v.setPadding(0, 0, 0, imeHeight - navBarHeight)
                } else {
                    // Soft keyboard hidden
                    v.setPadding(0, 0, 0, navBarHeight)
                }
                insets
            }
        }
    }

    override fun loadData() {
        activity?.let {
            viewModel.load()
            adapter = ContactAdapter(
                RouterMap.Contact.Select.Type.SELECT_MULTI,
                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE,
                it,
                binding.contactRecycler,
                "",
                selectUsersListener,
                null,
                true,
            ).adapter
        }
        binding.searchCancel.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.searchInput.addTextChangedListener {
            if (it.toString().isEmpty()) {
                adapter?.models = emptyList()
            } else {
                val mapKey = selectedPubkeys.associateBy { it }
                val map = selectedUsers?.associateBy { it.pubkey }
                val blockedMap = blockedPubkeys.associateBy { it }
                when (action) {
                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_MEMBER,
                    RouterMap.Contact.Select.SelectAction.GROUP_ADD_MEMBER,
                    RouterMap.Contact.Select.SelectAction.GROUP_CREATE,
                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE,
                        -> {
                        viewModel.search(null, it.toString(), map, mapKey, action)
                    }

                    RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER -> {
                        viewModel.searchChannelAddMember(it.toString(), map, mapKey, blockedMap)
                    }

                    RouterMap.Contact.Select.SelectAction.SHARE_ROOM,
                    RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD -> {
                        viewModel.searchShareRoom(selectedRooms, it.toString())
                    }

                    RouterMap.Contact.Select.SelectAction.SHARE_CONTACT_ROOM -> {
                        viewModel.searchShareContact(selectedRooms, it.toString())
                    }

                    RouterMap.Contact.Select.SelectAction.SHARE_GROUP_ROOM -> {
                        viewModel.searchShareGroup(selectedRooms, it.toString())
                    }

                    RouterMap.Contact.Select.SelectAction.SHARE_CHANNEL_ROOM -> {
                        viewModel.searchShareSavedChannel(selectedRooms, it.toString())
                    }

                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL,
                    RouterMap.Contact.Select.SelectAction.GROUP_ADD_ADMIN,
                    RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER,
                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL,
                        -> {
                        viewModel.searchGroupMember(groupId, it.toString(), map, mapKey, action)
                    }

                    else -> {
                        viewModel.search(groupId, it.toString(), map, mapKey, action)
                    }
                }
            }
        }
        binding.searchInput.showSoftInput(requireActivity().window)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            adapter?.models = it.data
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentSelectSearchContactBinding {
        return FragmentSelectSearchContactBinding.inflate(layoutInflater)
    }

    fun updateSelectUser(m: SelectContactItem) {
        val data = adapter?.models?.toMutableList()
        data?.forEach { i ->
            if (i is SelectContactItem && i.pubkey == m.pubkey) {
                i.isSelect = m.isSelect
            }
        }
        if (m.isSelect) {
            selectedUsers?.add(m)
        } else {
            selectedUsers?.removeIf { it.pubkey == m.pubkey }
        }
        adapter?.models = data
    }

    fun updateSelectRoom(m: SelectConversationRoomItem) {
        val data = adapter?.models?.toMutableList()
        data?.forEach { i ->
            if (i is SelectConversationRoomItem && i.id == m.id) {
                i.isSelect = m.isSelect
            }
        }
        if (m.isSelect) {
            selectedRooms?.add(m)
        } else {
            selectedRooms?.removeIf { it.id == m.id }
        }
        adapter?.models = data
    }

    override fun onDestroy() {
        binding.searchInput.hideSoftInput()//Hide the soft keyboard when the page closes
        super.onDestroy()
    }

}