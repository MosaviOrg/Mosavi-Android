package io.mosavi.android.contact

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnScrollListener
import com.drake.brv.BindingAdapter
import io.mosavi.android.base.fragment.BaseLazyVMFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.contact.adapter.ContactAdapter
import io.mosavi.android.contact.add.AddContactActivity
import io.mosavi.android.contact.databinding.FragmentContactListBinding
import io.mosavi.android.contact.model.IndexHover
import io.mosavi.android.contact.vm.ContactListVM
import io.mosavi.android.contact.widget.ContactSlider
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.SelectContactItem
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class ContactListFragment : BaseLazyVMFragment<ContactListVM, FragmentContactListBinding>() {

    @AttrValueAutowiredAnno
    var isHome: Boolean = false

    @AttrValueAutowiredAnno
    var type: Int = RouterMap.Contact.Select.Type.NORMAL

    @AttrValueAutowiredAnno
    var sourcePubkey: String? = null

    // Parameters for selection mode
    @AttrValueAutowiredAnno
    var groupId: String? = null

    @AttrValueAutowiredAnno
    var insets: IntArray? = null

    @AttrValueAutowiredAnno
    var selectAction: String? = null

    var selectUsersListener: OnSelectUsersListener? = null

    var searchListener: OnSearchListener? = null

    var selectedShareRooms: ArrayList<SelectConversationRoomItem>? = null //Rooms already selected for sharing

    var selectedShareUsers: List<SelectContactItem>? = null //Users already selected for sharing

    var selectedPubkeys = arrayOf<String>()

    /**
     * "Selected + locked set" computed and written by the VM in the CHANNEL_ADD_MEMBER scenario (existing members + intent preselection),
     * rendered as checked + disabled; used to sync with the search page. Stays empty for other selectActions.
     */
    var preselectedPubkeys = arrayOf<String>()

    /**
     * "Blocked set" computed and written by the VM in the CHANNEL_ADD_MEMBER scenario, rendered as disabled but **not checked**;
     * disjoint from [preselectedPubkeys]. Stays empty for other selectActions.
     */
    var blockedPubkeys = arrayOf<String>()
    // Selection mode

    @AttrValueAutowiredAnno
    var shareText: String? = null

    @AttrValueAutowiredAnno
    var shareUris: ArrayList<Uri>? = null

    @AttrValueAutowiredAnno
    var fromSearch: Boolean = false

    companion object {

        private const val CONTACT_SLIDER_MARKS_COUNT = 29

        fun newInstance(
            type: Int = RouterMap.Contact.Select.Type.NORMAL,
            sourcePubkey: String? = null,
            groupId: String? = null,
            selectAction: String? = null,
            insets: IntArray? = null,
            shareText: String? = null,
            shareUris: ArrayList<Uri>? = null,
            fromSearch: Boolean = false
        ): ContactListFragment {
            return ContactListFragment().apply {
                arguments = Bundle().apply {
                    putInt("type", type)
                    putString("sourcePubkey", sourcePubkey)
                    putString("groupId", groupId)
                    putString("selectAction", selectAction)
                    putIntArray("insets", insets)
                    putString("shareText", shareText)
                    putParcelableArrayList("shareUris", shareUris)
                    putBoolean("fromSearch", fromSearch)
                }
            }
        }
    }

    val searchActivityResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            when (result.resultCode) {
                Activity.RESULT_OK -> {
                    activity?.setResult(Activity.RESULT_OK, result.data)
                    activity?.onBackPressedDispatcher?.onBackPressed()
                }
            }
        }

    private var adapter: BindingAdapter? = null

    override fun obtainViewModel(): ContactListVM {
        return createFragmentViewModel<ContactListVM>().value
    }

    override fun obtainViewBinding(): FragmentContactListBinding {
        val b = FragmentContactListBinding.inflate(layoutInflater)
        insets = arguments?.getIntArray("insets")
        insets?.let {
            b.root.setPadding(0, it[1], 0, 0)
        }
        return b
    }

    override fun loadData() {
        when (type) {
            RouterMap.Contact.Select.Type.NORMAL -> {
                binding.contactToolbar.initToolbar(true, R.string.contacts_title)
                binding.contactToolbar.hideDivider()
                binding.contactToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_contact_add) {
                    activity?.let {
                        startActivity(AddContactActivity.intent(it))
                    }
                }
            }

            RouterMap.Contact.Select.Type.SELECT_SINGLE, RouterMap.Contact.Select.Type.SELECT_MULTI -> {
                when (selectAction) {
                    RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER -> {
                        binding.contactToolbar.initToolbar(
                            true,
                            R.string.group_select_member_list_title_remove
                        )
                    }

                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION -> {
                        binding.contactToolbar.initToolbar(
                            true,
                            R.string.group_member_list_title
                        )
                    }

                    RouterMap.Contact.Select.SelectAction.SHARE_ROOM, RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD -> {
                        binding.contactToolbar.initToolbar(R.string.se_select_chats_title) {
                            activity?.onBackPressedDispatcher?.onBackPressed()
                        }
                    }

                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL,
                    RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL,
                        -> {
                        binding.contactToolbar.initToolbar(R.string.group_call_select_member) {
                            activity?.onBackPressedDispatcher?.onBackPressed()
                        }
                        if (RemoteConfigUtils.getCallConfig().enableNewCallVersionTips) {
                            binding.tvContactTips.visible()
                        }
                    }

                    RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER,
                        -> {
                        binding.contactToolbar.initToolbar(R.string.group_transfer_select_new_owner_page_title) {
                            activity?.onBackPressedDispatcher?.onBackPressed()
                        }
                    }

                    RouterMap.Contact.Select.SelectAction.GROUP_ADD_ADMIN,
                        -> {
                        binding.contactToolbar.initToolbar(getStr(R.string.group_manage_admin_select_members_list_title)) {
                            activity?.onBackPressedDispatcher?.onBackPressed()
                        }
                    }

                    RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER,
                        -> {
                        binding.contactToolbar.initToolbar(R.string.channel_add_channel_members_page_title) {
                            activity?.onBackPressedDispatcher?.onBackPressed()
                        }
                    }


                    else -> {
                        binding.contactToolbar.initToolbar(
                            true,
                            R.string.group_select_member_list_title_add
                        )
                    }
                }
                binding.contactToolbar.hideDivider()
                binding.contactToolbar.setLeftMenuDrawable(io.mosavi.android.resource.R.drawable.ic_back_close) {
                    activity?.onBackPressedDispatcher?.onBackPressed()
                }
            }

            RouterMap.Contact.Select.Type.BLOCK -> {
                binding.contactToolbar.initToolbar(R.string.settings_blocked_list) {
                    activity?.onBackPressedDispatcher?.onBackPressed()
                }
            }
        }
        var contactAdapter: ContactAdapter? = null
        binding.contactSlider.setIndexHint(binding.contactHint)
        binding.contactSlider.setOnTouchingLetterChangedListener {
            var position = -1
            if (it == ContactSlider.DEFAULT_MARK) {
                position = 0
            } else {
                adapter?.models?.forEachIndexed { index, any ->
                    if (any is IndexHover && (any.index == it)) {
                        position = index
                    }
                }
            }
            if (position != -1) {
                (binding.contactRecycler.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(
                    position, 0
                )
            }
        }
        activity?.let {
            contactAdapter = ContactAdapter(
                type,
                selectAction,
                it,
                binding.contactRecycler,
                sourcePubkey,
                selectUsersListener,
                searchListener,
                fromSearch,
                searchActivityResult
            )
            contactAdapter.groupId = groupId
            adapter = contactAdapter.adapter
        }
        val data = mutableListOf<Any>()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            data.clear()
                            val marks = mutableListOf<String>()
                            it.data.forEach { h ->
                                if (h is IndexHover) {
                                    marks.add(h.index)
                                }
                            }
                            if (marks.isEmpty()) {
                                binding.contactSlider.gone()
                            } else {
                                binding.contactSlider.setMarks(marks)
                                binding.contactSlider.visible()
                                updateContactSliderLayout(marks.size)
                            }
                            data.addAll(it.data)
                            adapter?.models = data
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
                viewModel.uiDiffSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            val items = adapter?.models?.toMutableList()
                            items?.forEach { i ->
                                if (i is ContactItemDto && it.data.pubkey == i.pubkey) {
                                    i.alias = it.data.alias
                                    i.name = it.data.name
                                    i.displayName = it.data.displayName
                                    i.picture = it.data.picture
                                }
                            }
                            adapter?.models = items
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.load(this)
        recyclerScroll(data)
    }

    private fun updateContactSliderLayout(markCount: Int) {
        binding.contactRecycler.post {
            val recyclerHeight = binding.contactRecycler.height
            if (recyclerHeight <= 0) return@post
            binding.contactSlider.updateLayoutParams<ConstraintLayout.LayoutParams> {
                // Only compute the height; vertical position is left to the layout: the thumb is anchored between the list's top and bottom, bias 0.5 centers it
                height =
                    ((recyclerHeight - 76.dp2px()).coerceAtLeast(0) / CONTACT_SLIDER_MARKS_COUNT.toFloat() * (markCount + 1)).toInt()
            }
        }
    }

    private fun recyclerScroll(data: List<Any>) {
        binding.contactRecycler.addOnScrollListener(object : OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val firstPosition =
                    (recyclerView.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                if (firstPosition <= 0) {
                    binding.contactSlider.setCurrentLetter("")
                } else {
                    data[firstPosition].let {
                        if (it is IndexHover) {
                            binding.contactSlider.setCurrentLetter(it.index)
                        } else if (it is ContactItemDto) {
                            binding.contactSlider.setCurrentLetter(
                                it.getLetter() ?: ""
                            )
                        }
                    }
                }
            }
        })
    }

    fun removeSelectUser(model: SelectContactItem) {
        val items = adapter?.models?.toMutableList()
        items?.forEach { i ->
            if (i is SelectContactItem && i.pubkey == model.pubkey) {
                i.toggleSelect()
            }
        }
        adapter?.models = items
    }


    fun updateSelectRoom(model: SelectConversationRoomItem) {
        val items = adapter?.models?.toMutableList()
        items?.forEach { i ->
            if (i is SelectConversationRoomItem && i.id == model.id) {
                i.isSelect = model.isSelect
            }
        }
        if (model.isSelect) {
            selectedShareRooms?.add(model)
        } else {
            selectedShareRooms?.removeIf { it.id == model.id }
        }
        adapter?.models = items
    }

    fun syncSelectUser(datas: List<SelectContactItem>?, selectedPubkeys: Array<String>) {
        val map = datas?.associateBy { it.pubkey }
        val mapKey = selectedPubkeys.associateBy { it }
        val items = adapter?.models?.toMutableList()
        items?.forEach { i ->
            if (i is SelectContactItem) {
                if (i.isEnable) {
                    i.isSelect = map?.get(i.pubkey) != null
                    if (!i.isSelect) {
                        i.isSelect = mapKey[i.pubkey] != null
                        i.isEnable = !i.isSelect
                    }
                }
            }
        }
        adapter?.models = items
    }

    fun reload() {
        viewModel.load(selectAction)
    }

    fun getNeedApprovalPubkeys(): List<String> {
        return viewModel.approvalPubkeys.toList()
    }
}

interface OnSelectUsersListener {
    fun onSelectUser(fromSearch: Boolean, user: SelectContactItem)
    fun onSelectAllUser(fromSearch: Boolean, users: List<SelectContactItem>)
    fun onSelectRoom(fromSearch: Boolean, room: SelectConversationRoomItem)
    fun getSelectRooms(): Int
    fun onSelectRoomsUpToLimit()
}

interface OnSearchListener {
    fun onSearch(action: String?, searchAction: String? = null)
}
