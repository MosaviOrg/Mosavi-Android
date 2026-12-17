package io.mosavi.android.search

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import android.view.inputmethod.InputMethodManager
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION
import io.mosavi.android.base.manager.RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE
import io.mosavi.android.base.model.eventbus.FinishSelectContactEvent
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.base.widget.ClearEditText
import io.mosavi.android.media_preview.gallery.MediaGalleryActivity
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.SearchConversionResultDto
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.search.adapter.SearchAdapter
import io.mosavi.android.search.databinding.ActivitySearchBinding
import io.mosavi.android.search.model.JoinedChannelItem
import io.mosavi.android.search.model.UnjoinedChannelItem
import io.mosavi.android.search.util.SearchActivityUtils
import kotlinx.coroutines.launch
import java.util.UUID

class SearchActivity : BaseVMActivity<SearchVM, ActivitySearchBinding>() {

    private var adapter: SearchAdapter? = null

    private var type: String? = null

    var roomId: String? = null

    private var content: String? = null

    private var inConversation: Boolean = false

    private var isBlock: Boolean = false

    var sourceKey: String? = null

    var isSelectContact: Boolean = false

    var traceId: String? = null

    var input: String = ""

    var conversationPage = 1L

    var selectAction: String? = null

    /** Only the conversation profile page's "Search Chat History" entry passes these three; other entries don't show the photo/video shortcuts. */
    private val showMediaEntry: Boolean
        get() = type == TYPE_CONVERSATION && inConversation && !roomId.isNullOrEmpty()

    companion object {

        const val TYPE_CONTACT = "contact"
        const val TYPE_CONVERSATION = "conversation"
        const val TYPE_CONTACT_ADD = "contactAdd"
        const val TYPE_GROUP = "group"
        const val TYPE_GROUP_MEMBER = "group_member"
        const val TYPE_SAVED_GROUPS = "saved_groups"
        const val TYPE_SEARCH_CONVERSATION = "search_conversation"
        const val TYPE_MORE_CONTACT = "more_contact"
        const val TYPE_JOINED_CHANNEL = "joined_channel"
        const val TYPE_UNJOINED_CHANNEL = "unjoined_channel"
        const val TYPE_SAVED_CHANNEL = "saved_channel"


        private const val EXTRA_TYPE = "type"
        private const val EXTRA_ROOM_ID = "roomId"
        private const val EXTRA_CONTENT = "content"
        private const val EXTRA_IN_CONVERSATION = "inConversation"
        private const val EXTRA_TRACE_ID = "traceId"
        private const val EXTRA_SELECT_CONTACT = "selectContact"
        private const val EXTRA_BLOCK = "block"
        private const val EXTRA_SOURCE_KEY = "sourceKey"
        private const val EXTRA_SELECT_ACTION = "selectAction"

        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, SearchActivity::class.java).add(
                EXTRA_TRACE_ID, UUID.randomUUID().toString()
            ).toIntent()
        }

        fun intentByType(
            activity: SearchActivity,
            type: String,
            content: String,
        ): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TYPE, type).add(EXTRA_CONTENT, content)
                .add(EXTRA_TRACE_ID, activity.traceId).toIntent()
        }

        fun intentByRoom(
            activity: Activity,
            inConversation: Boolean,
            content: String,
            roomId: String?,
        ): Intent {
            val traceId = if (activity is SearchActivity) {
                activity.traceId
            } else {
                UUID.randomUUID().toString()
            }
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_ROOM_ID, roomId).add(EXTRA_TYPE, TYPE_CONVERSATION)
                .add(EXTRA_CONTENT, content).add(EXTRA_IN_CONVERSATION, inConversation)
                .add(EXTRA_TRACE_ID, traceId).toIntent()
        }

        fun intentBySelectContact(
            activity: Activity,
            sourceKey: String? = null,
            groupId: String? = null,
            selectAction: String? = null,
        ): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString())
                .add(EXTRA_TYPE, TYPE_CONTACT)
                .add(EXTRA_SOURCE_KEY, sourceKey)
                .add(EXTRA_ROOM_ID, groupId)
                .add(EXTRA_SELECT_CONTACT, true)
                .add(EXTRA_SELECT_ACTION, selectAction)
                .toIntent()
        }

        fun intentBySelectContactShareRoom(
            activity: Activity,
            groupId: String? = null,
            sourceKey: String? = null
        ): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString())
                .add(EXTRA_TYPE, TYPE_CONTACT)
                .add(EXTRA_SOURCE_KEY, sourceKey)
                .add(EXTRA_SELECT_CONTACT, false)
                .add(EXTRA_SELECT_ACTION, GROUP_MEMBER_SHARE)
                .add(EXTRA_ROOM_ID, groupId)
                .toIntent()
        }

        fun intentByContactBlock(activity: Activity): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString()).add(EXTRA_TYPE, TYPE_CONTACT)
                .add(EXTRA_BLOCK, true).toIntent()
        }

        fun intentByContactAdd(activity: Activity): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString()).add(EXTRA_TYPE, TYPE_CONTACT_ADD)
                .toIntent()
        }

        fun intentByGroupMembers(activity: Activity, groupId: String?): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString())
                .add(EXTRA_TYPE, TYPE_GROUP_MEMBER)
                .add(EXTRA_IN_CONVERSATION, true)
                .add(EXTRA_ROOM_ID, groupId)
                .toIntent()
        }

        fun intentByGroupMembersWithAction(
            activity: Activity,
            groupId: String?,
            action: String?
        ): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString())
                .add(EXTRA_TYPE, TYPE_GROUP_MEMBER)
                .add(EXTRA_IN_CONVERSATION, true)
                .add(EXTRA_ROOM_ID, groupId)
                .add(EXTRA_SELECT_ACTION, action)
                .toIntent()
        }


        fun intentBySavedGroup(activity: Activity): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString())
                .add(EXTRA_TYPE, TYPE_SAVED_GROUPS)
                .add(EXTRA_BLOCK, false).toIntent()
        }

        fun intentBySavedChannel(activity: Activity): Intent {
            return Intents.Builder().setClass(activity, SearchActivity::class.java)
                .add(EXTRA_TRACE_ID, UUID.randomUUID().toString())
                .add(EXTRA_TYPE, TYPE_SAVED_CHANNEL)
                .add(EXTRA_BLOCK, false).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivitySearchBinding {
        return ActivitySearchBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): SearchVM {
        return createViewModel<SearchVM>().value
    }

    override fun loadData() {
        type = intent.getStringExtra(EXTRA_TYPE)
        roomId = intent.getStringExtra(EXTRA_ROOM_ID)
        content = intent.getStringExtra(EXTRA_CONTENT)
        traceId = intent.getStringExtra(EXTRA_TRACE_ID)
        inConversation = intent.getBooleanExtra(EXTRA_IN_CONVERSATION, false)
        isSelectContact = intent.getBooleanExtra(EXTRA_SELECT_CONTACT, false)
        isBlock = intent.getBooleanExtra(EXTRA_BLOCK, false)
        sourceKey = intent.getStringExtra(EXTRA_SOURCE_KEY)
        selectAction = intent.getStringExtra(EXTRA_SELECT_ACTION)
        SearchActivityUtils.add(this)
        adapter = SearchAdapter(this, binding.searchRecycler, type, selectAction, roomId)
        if (SearchActivityUtils.isFirstLoaded()) {
            viewModel.load(isBlock)
        }
        if (!inConversation) {
            roomId?.let {
                viewModel.loadRoom(it)
            }
        }
        if (type == TYPE_CONVERSATION || type == TYPE_SEARCH_CONVERSATION || type == TYPE_JOINED_CHANNEL || type == TYPE_UNJOINED_CHANNEL || type == TYPE_SAVED_CHANNEL) {
            binding.searchRefresh.setOnLoadMoreListener {
                search()
            }
        }
        binding.searchRefresh.setEnableRefresh(false)
        binding.searchRefresh.setEnableLoadMore(false)
        lifecycleScope.launch { // Event for closing the contact search screen
            CoroutineEventBus.subscribe(FinishSelectContactEvent::class).collect { event ->
                finish()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            if (type == TYPE_CONVERSATION || type == TYPE_SEARCH_CONVERSATION) {
                                if (conversationPage == viewModel.firstPage) {
                                    adapter?.clear()
                                }
                                if (it.data.filterIsInstance<SearchConversionResultDto>().size < ConversationRepo.DEFAULT_PAGE_SIZE) {
                                    binding.searchRefresh.finishLoadMore()
                                    binding.searchRefresh.setEnableLoadMore(false)
                                } else {
                                    conversationPage++
                                    binding.searchRefresh.setEnableLoadMore(true)
                                    binding.searchRefresh.finishLoadMore()
                                }
                                adapter?.addMore(it.data)
                            } else if (type == TYPE_JOINED_CHANNEL || type == TYPE_UNJOINED_CHANNEL || type == TYPE_SAVED_CHANNEL) {
                                if (conversationPage == viewModel.firstPage) {
                                    adapter?.clear()
                                }
                                conversationPage++
                                if ((it.data.filterIsInstance<JoinedChannelItem>().size + it.data.filterIsInstance<UnjoinedChannelItem>().size) < ConversationRepo.DEFAULT_PAGE_SIZE) {
                                    binding.searchRefresh.finishLoadMore()
                                    binding.searchRefresh.setEnableLoadMore(false)
                                } else {
                                    binding.searchRefresh.setEnableLoadMore(true)
                                    binding.searchRefresh.finishLoadMore()
                                }
                                adapter?.addMore(it.data)
                            } else {
                                adapter?.update(it.data)
                            }
                        }

                        is UiState.Error -> {
                            // End the spinner when loading more fails; otherwise after a network error the spinner never stops and can't retry
                            dismissLoadingDialog()
                            binding.searchRefresh.finishLoadMore()
                        }

                        else -> {}
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiUnjoinedChannelSharedState.collect {
                    if (it is UiState.Success) {
                        adapter?.addUnjoinedChannels(it.data)
                    }
                }
            }
        }
        if (content.isNullOrEmpty()) {
            binding.searchInput.postDelayed({
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                binding.searchInput.requestFocus()
                imm.showSoftInput(binding.searchInput, InputMethodManager.SHOW_IMPLICIT)
            }, 200)
        }

        binding.searchInput.setClearListener(object : ClearEditText.OnClearListener {
            override fun clear() {
                conversationPage = 1
                search()
            }
        })
        binding.searchMediaEntryGallery.setOnClickListener {
            roomId?.let { id -> startActivity(MediaGalleryActivity.intent(this, id)) }
        }
        binding.searchMediaEntry.visible(showMediaEntry && input.isEmpty())
        binding.searchBack.visible(!SearchActivityUtils.isOnly(traceId))
        binding.searchBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.searchCancel.setOnClickListener { SearchActivityUtils.remove(traceId) }
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {

            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val c = s.toString()
                input = c
                conversationPage = 1
                search()
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })
        content?.let { c ->
            binding.searchInput.setText(c)
            binding.searchInput.setSelection(c.length)
        }
    }

    private fun search() {
        binding.searchMediaEntry.visible(showMediaEntry && input.isEmpty())
        if (input.isEmpty()) {
            if (inConversation) {
                adapter?.clear()
                return
            } else if (roomId.isNullOrEmpty()) {
                adapter?.clear()
                return
            } else if (selectAction == GROUP_MEMBER_SHARE || selectAction == GROUP_MEMBER_MENTION) {
                adapter?.clear()
                return
            } else {
                adapter?.clear()
                return
            }
        }
        type?.let { t ->
            when (t) {
                TYPE_CONTACT_ADD -> {
                    viewModel.searchAddContact(input)
                }

                TYPE_GROUP_MEMBER -> {
                    viewModel.searchGroupMember(input, roomId, selectAction)
                }

                TYPE_SAVED_GROUPS -> {
                    viewModel.searchSavedGroups(input)
                }

                TYPE_SEARCH_CONVERSATION -> {
                    viewModel.searchConversation(input, conversationPage)
                }

                TYPE_JOINED_CHANNEL -> {
                    viewModel.searchJoinedChannel(input, conversationPage)
                }

                TYPE_UNJOINED_CHANNEL -> {
                    showLoadingDialog()
                    viewModel.searchUnjoinedChannel(input, conversationPage)
                }

                TYPE_SAVED_CHANNEL -> {
                    viewModel.searchSavedChannel(input, conversationPage)
                }

                else -> {
                    viewModel.search(t, input, roomId, conversationPage, isBlock, selectAction)
                }
            }
        } ?: run {
            viewModel.search(input, isBlock)
        }
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.searchRefresh.setPadding(0, 0, 0, systemBars.bottom)
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.conversationMap.clear()
        SearchActivityUtils.remove(this)
    }
}