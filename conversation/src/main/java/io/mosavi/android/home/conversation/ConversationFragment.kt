package io.mosavi.android.home.conversation

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.inputmethod.EditorInfo
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnScrollListener
import com.drake.brv.BindingAdapter
import com.drake.brv.listener.OnBindViewHolderListener
import io.mosavi.android.base.dialog.PermissionReasonDialog
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.fragment.BaseVMFragment
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.LoginMessageHistoryTask
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.model.eventbus.ChannelMentionSelectedEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.AudioPlayer
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.dealBadgeCount
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.showPermissionDialog
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.R
import io.mosavi.android.home.adapter.ConversationAdapter
import io.mosavi.android.home.adapter.ModuleMoreAdapter
import io.mosavi.android.home.adapter.OnClickListener
import io.mosavi.android.home.conversation.profile.ConversationProfileActivity
import io.mosavi.android.home.conversation.vm.ConversationVM
import io.mosavi.android.home.databinding.FragmentConversationBinding
import io.mosavi.android.home.model.DateConversationMessage
import io.mosavi.android.home.model.FileConversationMessage
import io.mosavi.android.home.model.GroupCallTop
import io.mosavi.android.home.model.GroupStatus
import io.mosavi.android.home.model.IConversationMessage
import io.mosavi.android.home.model.QuoteConversationMessage
import io.mosavi.android.home.model.RecallConversationMessage
import io.mosavi.android.home.model.TempConversationMessage
import io.mosavi.android.home.model.UserNameMentionable
import io.mosavi.android.home.util.DraftManager
import io.mosavi.android.home.util.MessageWindowManager
import io.mosavi.android.home.util.RecallMessageCacheManager
import io.mosavi.android.home.widget.ConversationTopView
import io.mosavi.android.home.widget.text
import io.mosavi.android.media_preview.filetrasnfer.FilePickerManager
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.res.BurnCountdownMessage
import io.mosavi.android.sdk.nostr.model.CallType
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GROUP_MENTION_ALL_KEY
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.OnMainBadgeListener
import io.mosavi.android.toolkit.keyboard.SoftInput
import io.mosavi.android.toolkit.keyboard.hideSoftInput
import io.mosavi.android.toolkit.keyboard.setWindowSoftInput
import io.mosavi.android.toolkit.keyboard.showSoftInput
import com.google.android.material.checkbox.MaterialCheckBox
import com.hjq.toast.Toaster
import com.linkedin.android.spyglass.mentions.Mentionable
import com.linkedin.android.spyglass.tokenization.impl.WordTokenizer
import com.linkedin.android.spyglass.tokenization.impl.WordTokenizerConfig
import com.linkedin.android.spyglass.ui.MentionsEditText.MentionWatcher
import com.luck.picture.lib.entity.LocalMedia
import com.scwang.smart.refresh.layout.constant.RefreshState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference
import java.text.BreakIterator
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

class ConversationFragment : BaseVMFragment<ConversationVM, FragmentConversationBinding>() {

    private var unreadCountPair: Pair<Int, String>? = null
    private var textSize: Float = 0f
    private var conversationAdapter: ConversationAdapter? = null
    private var moduleMoreAdapter: ModuleMoreAdapter? = null
    private var quoteEventId: String? = null
    private var isLoadMore = false
    private var inputFocus = false
    private var voiceFragment: VoiceFragment? = null
    private var requestAudioPermissionsLauncher: ActivityResultLauncher<String>? = null
    private var voiceTouchEvent: MotionEvent? = null
    private var isPreLoad = false
    private var mentions = mutableListOf<UserNameMentionable>()
    private var paddingBottom = 0
    private var onMainBadgeListener = object : OnMainBadgeListener {

        override fun onBadgeChange(map: Map<String, Int>) {
            renderToolbarBadge(map)
        }

    }
    private var currentGroupCall: GroupCallTop? = null

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var isTextSizeExample: Boolean = false

    @AttrValueAutowiredAnno
    var msgId: String? = null

    @AttrValueAutowiredAnno
    var type: Int = RouterMap.Conversation.Detail.Type.NORMAL

    private var hasLeft = false

    private var isSendButtonShowed = false
    private var isFirstLocalShow = false //Whether this is the first entry, showing the local database first
    private var isCanRefresh = true  //Whether history can currently be loaded upward
    var isChannelMuted = false //Whether this is a channel and it is muted
        private set

    companion object {

        fun newInstance(pubkey: String?, msgId: String? = null, type: Int) =
            ConversationFragment().apply {
                arguments = Bundle().apply {
                    putString("pubkey", pubkey)
                    putString("msgId", msgId)
                    putInt("type", type)
                }
            }

        fun newTextSizeExampleInstance() = ConversationFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", "example")
                putBoolean("isTextSizeExample", true)
            }
        }

    }

    override fun obtainViewModel(): ConversationVM {
        return createFragmentViewModel<ConversationVM>().value
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FilePickerManager.init(activity)
    }

    override fun loadData() {
        setWindowSoftInput(
            float = binding.conversationInputLayout,
            transition = binding.conversationInputLayout,
            editText = binding.conversationInput,
            setPadding = true,
            onChanged = {
                if (SoftInput.isNotSupportWindowInsets) {
                    binding.conversationRefresh.setPadding(0, 0, 0, -it.toInt())
                }
            })
        pubkey?.let {
            load(it)
        } ?: run {
            viewModel.placeholderPubkey()
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun load(key: String) {
        if (isTextSizeExample) {
            binding.conversationInputLayout.gone()
            binding.conversationToolbar.gone()
        } else {
            ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
                val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                paddingBottom = systemBars.bottom
                binding.conversationBottom.updateLayoutParams<MarginLayoutParams> {
                    height = if (systemBars.bottom == 0) {
                        1.dp2px()
                    } else {
                        systemBars.bottom
                    }
                }
                insets
            }
        }
        requestAudioPermissionsLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { state: Boolean ->
                if (!state) {
                    val reference = WeakReference<Activity>(activity)
                    reference.get()?.showPermissionDialog(PermissionReasonDialog.MICROPHONE)
                }
            }
        textSize = UserManager.getCurrentUserProfile()?.textSize ?: resources.getDimension(
            io.mosavi.android.resource.R.dimen.font_body_large
        )
        conversationRecyclerListener()
        activity?.let {
            conversationAdapter = ConversationAdapter(
                it as AppCompatActivity, this, textSize, binding.conversationRecycler
            )
        }
        lifecycleScope.launch {
            // Channel @ selection completed event: remove the triggering "@" and insert the mention (replaces the old forwardForResult, avoiding a double closing animation of the selection page).
            CoroutineEventBus.subscribe(ChannelMentionSelectedEvent::class).collect { event ->
                if (event.channelId != pubkey) return@collect
                val text = binding.conversationInput.text
                if (text.isNotEmpty() && text.last() == '@') {
                    text.delete(text.length - 1, text.length)
                }
                val showSendingButton =
                    UserManager.getCurrentUserProfile()?.isSendButtonVisible ?: true
                showMentions(event.pubkeys, showSendingButton, event.names)
            }
        }
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(RecallConversationMessage::class).collect { event ->
                if (event.conversation.chatId == key) {
                    RecallMessageCacheManager.get(event.conversation.id)?.let {
                        binding.conversationInput.append(it.content)
                        if (!it.quoteId.isNullOrEmpty()) {
                            ConversationRepo.instance.safeQueryConversationItemDto(it.quoteId)
                                ?.let { c ->
                                    if (c.type != MessageType.RECALL.value && c.deletedAt == null) {
                                        showQuote(it.quoteId, c)
                                    }
                                }
                        }
                        it.mentions?.let { ms ->
                            if (ms.isNotEmpty()) {
                                mentions.addAll(ms)
                            }
                        }
                    } ?: run {
                        Toaster.show(io.mosavi.android.sdk.model.getStr(R.string.message_recall_edit_expired))
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            when (it.data.first) {
                                viewModel.FIRST_LOADING_MESSAGE -> {
                                    if (it.data.second.isEmpty()) {
                                        binding.conversationRefresh.autoRefreshAnimationOnly()
                                    } else {
                                        isFirstLocalShow = true
                                        load(it)
                                    }
                                }

                                viewModel.UPDATE_MESSAGE -> {
                                    L.d { "UPDATE MESSAGE :${it.data.second.toJson()}" }
                                    conversationAdapter?.update(it.data.second)
                                    addBurnMessages()
                                }

                                viewModel.REFRESH_MESSAGE -> {
                                    load(it)
                                }

                                viewModel.DELETE_MESSAGE -> {
                                    conversationAdapter?.delete(it.data.second as List<String>)
                                    if (isCanRefresh) {
                                        val firstVisiblePosition =
                                            (binding.conversationRecycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                                        if (firstVisiblePosition == 0) {
                                            if (!binding.conversationRefresh.isRefreshing) {
                                                binding.conversationRefresh.refresh()
                                            }
                                        }
                                    }
                                }

                                viewModel.CREATE_MESSAGE -> {
                                    MessageWindowManager.release()
                                    L.d { "CREATE MESSAGE :${it.data.second.toJson()}" }
                                    conversationAdapter?.addPosition(it.data.second)
                                    val lastVisibleItemPosition =
                                        (binding.conversationRecycler.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                                    if (it.data.third == 1) {
                                        conversationPosition(conversationAdapter?.getRecentPosition())
                                    } else if ((conversationAdapter?.getModelSize()
                                            ?: 0) - 6 < lastVisibleItemPosition
                                    ) {
                                        conversationPosition(conversationAdapter?.getRecentPosition())
                                    }
                                }

                                viewModel.LOADMORE_MESSAGE -> {
                                    load(it)
                                }

                                viewModel.ROOM_INFO -> {
                                    unreadCountPair = it.data.second[0] as Pair<Int, String>?
                                    val useVoice = it.data.second[1] as Boolean
                                    binding.conversationVoice.isChecked = useVoice
                                    changeVoiceInput(useVoice)
                                }

                                viewModel.CREATE_POSITION_MESSAGE -> {
                                    MessageWindowManager.release()
                                    conversationAdapter?.addByPosition(it.data.second)
                                    conversationPosition(conversationAdapter?.getRecentPosition())
                                }

                                viewModel.LOCATED_MESSAGE -> {
                                    MessageWindowManager.release()
                                    loadMore(true)
                                    conversationAdapter?.clearModels()
                                    conversationAdapter?.addMore(it.data.second)
                                    conversationPosition(msgId, it.data.second.isEmpty())
                                }

                                viewModel.CLEAR_ALL -> {
                                    conversationAdapter?.clearModels()
                                }

                                viewModel.CONTACT -> {
                                    val dto = it.data.second.getOrNull(0)
                                    if (dto is ContactItemDto) {
                                        renderTitle(
                                            dto.getShowName(), it.data.second.getOrNull(1)
                                        )
                                        if (viewModel.isPrivate()) {
                                            conversationAdapter?.updateTargetAvatar(
                                                dto.pubkey,
                                                dto.picture
                                            )
                                        }
                                    }
                                    val remark = it.data.second.getOrNull(2)
                                    if (remark != null) {
                                        binding.toolbarSubtitle.text = remark as String
                                        if (binding.toolbarBurnState.isGone) binding.toolbarSubtitle.visible()
                                    } else {
                                        binding.toolbarSubtitle.gone()
                                    }
                                    showSubTitleLayout()

                                    if (isGroup() || isChannel()) {
                                        conversationAdapter?.updateShowName(it.data.third == 1)
                                    }
                                }

                                viewModel.GROUP_IN -> {
                                    if (it.data.third == GroupStatus.LEAVE.status) {
                                        hasLeft = true
                                        binding.conversationInputLayout.invisible()
                                        binding.conversationDisabledTip.visible()
                                        binding.conversationMoreLayout.gone()
                                        binding.conversationDisabledText.setText(if (viewModel.isGroup()) R.string.group_chat_chat_disable_exited else R.string.channel_chat_cannot_send_after_leave_tip)
                                    } else if (it.data.third == GroupStatus.DISBANDED.status) {
                                        hasLeft = true
                                        binding.conversationInputLayout.invisible()
                                        binding.conversationDisabledTip.visible()
                                        binding.conversationMoreLayout.gone()
                                        binding.conversationDisabledText.setText(if (viewModel.isGroup()) R.string.group_chat_chat_disable_disbanded else R.string.channel_profile_manage_dissolve_channel_cannot_send_message_tip)
                                    } else {
                                        if (it.data.second.isEmpty()) {
                                            hasLeft = false
                                            isChannelMuted = false
                                            binding.conversationVoiceInput.setTextSize(
                                                TypedValue.COMPLEX_UNIT_PX,
                                                resources.getDimension(io.mosavi.android.resource.R.dimen.font_title_extra_large)
                                            )
                                            binding.conversationVoiceInput.setText(R.string.audio_message_hold_to_talk)
                                            binding.conversationInputLayout.visible()
                                            binding.conversationInputLayout.alpha = 1f
                                            binding.conversationBottom.alpha = 1f
                                            binding.conversationInputLayout.isEnabled = true
                                            binding.conversationDisabledTip.gone()
                                            binding.conversationVoice.isEnabled = true
                                            binding.conversationModuleEmoji.isEnabled = true
                                            binding.conversationModuleMore.isEnabled = true
                                            changeVoiceInput(binding.conversationVoice.isChecked)
                                        } else {
                                            isChannelMuted = true
                                            binding.conversationVoiceInput.setTextSize(
                                                TypedValue.COMPLEX_UNIT_PX,
                                                resources.getDimension(io.mosavi.android.resource.R.dimen.font_body_medium)
                                            )
                                            binding.conversationVoiceInput.setText(R.string.channel_chat_mute_all_members_enabled_input_area_hint)
                                            binding.conversationInputLayout.alpha = 0.3f
                                            binding.conversationBottom.alpha = 0.3f
                                            binding.conversationInputLayout.isEnabled = false
                                            binding.conversationVoice.isEnabled = false
                                            binding.conversationModuleEmoji.isEnabled = false
                                            binding.conversationModuleMore.isEnabled = false
                                            binding.conversationInputLayout.visible()
                                            binding.conversationVoiceInput.visible()
                                            binding.conversationMoreLayout.gone()
                                            binding.conversationMoreDivider.gone()
                                            binding.conversationInput.gone()
                                            binding.conversationQuote.gone()
                                        }
                                    }
                                }

                                viewModel.GROUP_TOP -> {
                                    binding.conversationTopLayout.removeAllViews()
                                    val items = it.data.second
                                    currentGroupCall = items[0] as GroupCallTop
                                    val size = items[1] as Int
                                    val notice = items[2] as String
                                    val transferInvite = items[3]
                                    activity?.let { a ->
                                        currentGroupCall?.let { gc ->
                                            val top = ConversationTopView(a, null)
                                            top.setTopInfo(
                                                pubkey,
                                                gc,
                                                size,
                                                notice,
                                                transferInvite,
                                            )
                                            binding.conversationTopLayout.addView(top)
                                        }
                                    }
                                }

                                viewModel.UPDATE_BURN_TIME -> {
                                    val message = it.data.second.first() as BurnCountdownMessage
                                    val firstVisiblePosition =
                                        (binding.conversationRecycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                                    val lastVisiblePosition =
                                        (binding.conversationRecycler.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                                    val indexOfFirst = conversationAdapter?.getModels()
                                        ?.indexOfFirst { item -> item is IConversationMessage && message.msgId == item.conversation.id }
                                    if (binding.conversationRecycler.scrollState == RecyclerView.SCROLL_STATE_IDLE) {
                                        indexOfFirst?.let { index ->
                                            if (index in firstVisiblePosition..lastVisiblePosition) {
                                                conversationAdapter?.updateTargetCountdown(message)
                                            }
                                        }
                                    } else if (binding.conversationRecycler.scrollState == RecyclerView.SCROLL_STATE_DRAGGING) {
                                        indexOfFirst?.let { index ->
                                            if (index in firstVisiblePosition..lastVisiblePosition) {
                                                debounceUpdateBurnJob?.cancel()
                                                debounceUpdateBurnJob = lifecycleScope.launch {
                                                    updateBurnMessages.add(message)
                                                    delay(200)
                                                    updateBurnMessages.forEach { item ->
                                                        //Update disappearing message countdown progress within the current visible range
                                                        conversationAdapter?.updateTargetCountdown(
                                                            item
                                                        )
                                                    }
                                                    updateBurnMessages.clear()
                                                }
                                            }
                                        }
                                    }
                                }

                                viewModel.BURN_TTL -> {
                                    val barTTL = it.data.second.first() as Long
                                    if (barTTL > 0) {
                                        binding.toolbarBurnState.text =
                                            TimeUtils.parseTTL(barTTL).third
                                        binding.toolbarBurnState.visible()
                                        binding.toolbarSubtitle.gone()
                                    } else {
                                        binding.toolbarBurnState.gone()
                                        if (!binding.toolbarSubtitle.text.isNullOrEmpty()) binding.toolbarSubtitle.visible()
                                    }
                                    showSubTitleLayout()
                                }
                            }
                        }

                        is UiState.Error -> {
                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.load(this, key, isTextSizeExample, msgId)
        loadMore(false)
        binding.conversationRefresh.onRefresh {
            if (isCanRefresh) {
                loadMoreData()
            }
        }
        binding.conversationRefresh.onLoadMore {
            refreshData()
        }
        binding.textSend.setOnClickListener {
            handleSendTextMessage(key)
        }
        DraftManager.get(key)?.let {
            binding.conversationInput.text = it.content
            binding.conversationInput.setSelection(it.content?.length ?: 0)
            val currentUser = UserManager.getCurrentUserProfile()
            val showSendingButton = currentUser?.isSendButtonVisible ?: true
            if (!it.content.isNullOrBlank() && showSendingButton) {
                showSendButton()
            }
            showEmojiActions(it.content)
            if (!it.quoteId.isNullOrEmpty()) {
                ConversationRepo.instance.safeQueryConversationItemDto(it.quoteId)?.let { c ->
                    if (c.type != MessageType.RECALL.value && c.deletedAt == null) {
                        showQuote(it.quoteId, c)
                    }
                }
            }
            it.mentions?.let { ms ->
                if (ms.isNotEmpty()) {
                    mentions.addAll(ms)
                }
            }
        } ?: kotlin.run {
            showEmojiActions(null)
        }
        binding.toolbarBack.setOnClickListener {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        val s = MainPageService::class.service(RouterMap.Tab.TAB_HOME)
        renderToolbarBadge(s?.getBadge() ?: hashMapOf())
        s?.addOnMainBadgeListener(onMainBadgeListener)
        binding.toolbarMore.setOnClickListener {
            activity?.let { a ->
                if (viewModel.isChannel()) {
                    a.startActivity(
                        ConversationProfileActivity.intent(
                            a, pubkey, ConversationRoomType.CHANNEL.value
                        )
                    )
                } else if (viewModel.isGroup()) {
                    a.startActivity(
                        ConversationProfileActivity.intent(
                            a, pubkey, ConversationRoomType.PRIVATE_GROUP.value
                        )
                    )
                } else {
                    a.startActivity(
                        ConversationProfileActivity.intent(
                            a, pubkey, ConversationRoomType.PRIVATE.value
                        )
                    )
                }
            }
        }
        binding.conversationVoice.setOnCheckedChangeListener { buttonView, isChecked ->
            viewModel.updateUseVoice(isChecked)
            changeVoiceInput(isChecked)
            if (isChecked) {
                binding.conversationInput.clearFocus()
            } else {
                binding.conversationInput.requestFocus()
            }
        }
        binding.conversationVoiceInput.setOnTouchListener { v, event ->
            if (isChannelMuted) {
                return@setOnTouchListener true
            }
            if (event.action == MotionEvent.ACTION_DOWN) {
                voiceTouchEvent = event
                conversationAdapter?.cancelAllPlayVoice()
                startRecord()
                binding.conversationVoiceInput.isPressed = true
                return@setOnTouchListener true
            } else if (event.action == MotionEvent.ACTION_UP) {
                binding.conversationVoiceInput.isPressed = false
                binding.conversationVoiceInput.text = getString(R.string.audio_message_hold_to_talk)
            }
            voiceFragment?.setTouchEvent(event)
            return@setOnTouchListener false
        }
        binding.conversationModuleMore.setOnSingleClickListener {
            if (binding.conversationMoreLayout.isVisible) {
                binding.conversationInput.requestFocus()
                binding.conversationMoreLayout.gone()
                binding.conversationMoreRecyclerx.gone()
                binding.conversationMoreDivider.gone()
            } else {
                binding.conversationMoreLayout.visible()
                binding.conversationMoreEmojiGroup.gone()
                binding.conversationInput.clearFocus()
                viewModel.updateUseVoice(false)
                binding.conversationVoiceInput.gone()
                binding.conversationInput.visible()
                if (binding.conversationQuote.text.trim().isNotEmpty()) {
                    binding.conversationQuote.visible()
                }
                binding.conversationVoice.checkedState = MaterialCheckBox.STATE_INDETERMINATE
                binding.conversationMoreDivider.visible()
                binding.conversationMoreRecyclerx.visible()
                conversationPosition(conversationAdapter?.getRecentPosition())
                checkSendButtonState(binding.conversationVoice.isChecked)
            }
        }
        binding.conversationUnreadCount.setOnSingleClickListener {
            binding.conversationUnreadCount.gone()
            conversationPosition(unreadCountPair?.second, false)
            unreadCountPair = null
        }

        val currentUser = UserManager.getCurrentUserProfile()
        val showSendingButton = currentUser?.isSendButtonVisible ?: true

        if (showSendingButton) {
            binding.conversationInput.imeOptions = EditorInfo.IME_ACTION_DONE
            binding.conversationInput.setOnEditorActionListener { v, actionId, event ->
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
        } else {
            binding.conversationInput.imeOptions = EditorInfo.IME_ACTION_SEND
            binding.conversationInput.setOnEditorActionListener { v, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    handleSendTextMessage(key = key)
                } else {
                    false
                }
            }
        }

        val actionModeCallback = object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                mode?.menuInflater?.inflate(R.menu.menu_conversation_input, menu)
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                return false
            }

            override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
                if (item?.itemId == R.id.ic_conversation_input) {
                    binding.conversationInput.append("\n")
                    return true
                }
                return false
            }

            override fun onDestroyActionMode(mode: ActionMode?) {

            }

        }
        binding.conversationInput.customSelectionActionModeCallback = actionModeCallback
        binding.conversationInput.customInsertionActionModeCallback = actionModeCallback
        binding.conversationInput.setOnFocusChangeListener { _, hasFocus ->
            inputFocus = hasFocus
            if (hasFocus) {
                binding.conversationModuleEmoji.isChecked = false
                binding.conversationMoreDivider.gone()
                binding.conversationInput.showSoftInput(requireActivity().window)
                conversationPosition(conversationAdapter?.getRecentPosition())
            } else {
                binding.conversationInput.hideSoftInput()
            }
        }
        val wtc = WordTokenizerConfig.Builder().setWordBreakChars(" ").build()
        binding.conversationInput.tokenizer = WordTokenizer(wtc)
        binding.conversationInput.textSize = textSize
        binding.conversationInput.addMentionWatcher(object : MentionWatcher {
            override fun onMentionAdded(p0: Mentionable, p1: String, p2: Int, p3: Int) {

            }

            override fun onMentionDeleted(p0: Mentionable, p1: String, p2: Int, p3: Int) {
            }

            override fun onMentionPartiallyDeleted(p0: Mentionable, p1: String, p2: Int, p3: Int) {
                if (p0 is UserNameMentionable) {
                    mentions.removeIf { p0.pubkey == it.pubkey }
                    DraftManager.save(
                        key, binding.conversationInput.text, quoteEventId, mentions
                    )
                }
            }
        })
        binding.conversationInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val triggerMention = s?.endsWith("@") == true && count > 0 && !viewModel.isPrivate()
                when {
                    triggerMention && viewModel.isGroup() -> {
                        Router.with(activity).host(RouterMap.Contact.HOST)
                            .path(RouterMap.Contact.Select.PATH)
                            .putString(RouterMap.Contact.Select.Params.GROUP_ID, pubkey).putInt(
                                RouterMap.Contact.Select.Params.TYPE,
                                RouterMap.Contact.Select.Type.SELECT_SINGLE
                            ).putString(
                                RouterMap.Contact.Select.Params.ACTION,
                                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION
                            ).requestCodeRandom().forwardForResult {
                                val pubkeys =
                                    it.data?.getStringArrayExtra(RouterMap.Contact.Select.Params.SELECTED_PUBKEYS)
                                if (pubkeys.isNullOrEmpty()) {
                                    return@forwardForResult
                                }
                                binding.conversationInput.text.delete(s.length - 1, s.length)
                                showMentions(pubkeys, showSendingButton)
                            }
                    }

                    triggerMention && viewModel.isChannel() -> {
                        // Channel @: a regular forward opens the selection page; the selected result is delivered back via ChannelMentionSelectedEvent,
                        // so the selection page (and its search page) close in the same frame, avoiding a double closing animation.
                        Router.with(activity).host(RouterMap.Contact.HOST)
                            .path(RouterMap.Contact.Channel.MemberEdit.PATH)
                            .putString(
                                RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID, pubkey
                            ).putString(
                                RouterMap.Contact.Channel.MemberEdit.Params.ACTION,
                                RouterMap.Contact.Channel.MemberEdit.Action.MENTION
                            ).forward()
                    }

                    else -> {
                        s?.let { i ->
                            DraftManager.save(key, i, quoteEventId, mentions)
                        }
                    }
                }
                showEmojiActions(s)
            }

            override fun afterTextChanged(s: Editable?) {
                showSendBtn(showSendingButton, s?.isNotBlank() == true)
            }
        })

        binding.conversationQuote.setOnClearListener {
            clearQuote(key)
        }
        initModuleMoreRecycler()
        if (LoginMessageHistoryTask.isSyncingHistory()) {
            Toaster.showLong(R.string.chat_main_loading_history_toast)
        }
        binding.conversationModuleEmoji.setOnCheckedChangeListener { _, isCheck ->
            if (isCheck) {
                binding.conversationMoreLayout.visible()
                binding.conversationMoreRecyclerx.gone()
                binding.conversationMoreEmojiGroup.visible()
                binding.conversationInput.hideSoftInput()
                viewModel.updateUseVoice(false)
                binding.conversationVoiceInput.gone()
                binding.conversationInput.visible()
                binding.conversationInput.clearFocus()
                if (binding.conversationQuote.text.trim().isNotEmpty()) {
                    binding.conversationQuote.visible()
                }
                binding.conversationVoice.checkedState = MaterialCheckBox.STATE_INDETERMINATE
                binding.conversationMoreDivider.gone()
                conversationPosition(conversationAdapter?.getRecentPosition())
            } else {
                binding.conversationInput.requestFocus()
                binding.conversationMoreLayout.gone()
            }
        }
        binding.conversationModuleEmoji.viewTreeObserver.addOnGlobalLayoutListener {
            binding.conversationModuleEmoji.isChecked =
                binding.conversationMoreEmojiGroup.isVisible && binding.conversationMoreLayout.isVisible
        }
        binding.conversationMoreEmojiPicker.setOnEmojiPickedListener {
            val editable = binding.conversationInput.text
            val cursor = binding.conversationInput.selectionStart.coerceAtLeast(0)
            editable.insert(cursor, it.emoji)
            binding.conversationInput.setSelection(cursor + it.emoji.length)
        }
        binding.conversationMoreEmojiDelete.setOnClickListener {
            deletePreviousGrapheme()
        }
        binding.conversationMoreEmojiSend.setOnSingleClickListener {
            handleSendTextMessage(key)
        }
    }

    private fun showSendBtn(showSendingButton: Boolean, hasText: Boolean) {
        if (showSendingButton) {
            if (hasText && !isSendButtonShowed) {
                showSendButton()
            } else if (!hasText && isSendButtonShowed) {
                hideSendButton()
            }
        }
    }

    private fun showSubTitleLayout() {
        if (binding.toolbarSubtitle.isGone && binding.toolbarBurnState.isGone) {
            binding.llSubtitle.gone()
        } else {
            binding.llSubtitle.visible()
        }
    }

    private fun showEmojiActions(s: CharSequence?) {
        val isNotEmpty = s?.isNotBlank() == true
        binding.conversationMoreEmojiSend.isEnabled = isNotEmpty
        binding.conversationMoreEmojiDelete.isEnabled = isNotEmpty
    }

    private fun deletePreviousGrapheme() {
        val text = binding.conversationInput.text.toString()
        if (text.isEmpty()) return

        val cursor = binding.conversationInput.selectionStart
        if (cursor <= 0) return

        val iterator = BreakIterator.getCharacterInstance(Locale.getDefault())
        iterator.setText(text)

        val prev = iterator.preceding(cursor)
        val editable = binding.conversationInput.text
        editable.delete(prev, cursor)
    }

    private fun showSendButton() {
        isSendButtonShowed = true
        binding.textSend.visibility = View.VISIBLE
    }

    private fun hideSendButton() {
        isSendButtonShowed = false
        binding.textSend.gone()
    }

    private fun handleSendTextMessage(key: String): Boolean {
        val chatInputConfig = RemoteConfigUtils.getChatConfig()
        val content = binding.conversationInput.text.toString()
        if (content.encodeToByteArray().size > chatInputConfig.maxBytesOfMsgText) {
            val f = AlertDialogFragment.newInstance(
                R.string.msg_too_long_err_title,
                R.string.msg_too_long_err_content,
                null,
                R.string.universal_ok_button
            )
            f.show(childFragmentManager, AlertDialogFragment.TAG)
            return true
        }

        if (content.trim().isNotEmpty()) {
            MessageUtil.checkChannelAnonymous(activity, pubkey) {
                val sendEvent = viewModel.sendMessage(
                    content,
                    MessageType.TEXT,
                    quoteEventId = quoteEventId,
                    mentions = mentions.mapNotNull { it.pubkey })
                if (sendEvent != null) {
                    RecallMessageCacheManager.save(
                        sendEvent.id, binding.conversationInput.text, quoteEventId, mentions
                    )
                }
                mentions.clear()
                lifecycleScope.launch(Dispatchers.Main) {
                    clearQuote(key)
                    binding.conversationInput.setText("")
                }
            }
            return true
        } else {
            Toaster.show(R.string.chat_single_content_blank_content)
            return true
        }
    }

    private fun renderToolbarBadge(map: Map<String, Int>) {
        var count = 0
        map.forEach { (k, v) ->
            if (k != pubkey) {
                count += v
            }
        }
        lifecycleScope.launch(Dispatchers.Main) {
            binding.toolbarBackBadge.dealBadgeCount(count)
            binding.toolbarBackBadge.visible(count > 0)
        }
    }

    /**
     * Inserts an @ mention.
     *
     * @param names display names matching [pubkeys] one-to-one; in channels they are returned by the selection page along with the result (members may not be in the local DB).
     *   When null (groups), names are looked up locally via [ConversationVM.queryGroupMember].
     */
    private fun showMentions(
        pubkeys: Array<String>,
        showSendingButton: Boolean,
        names: Array<String>? = null,
    ) {
        val isAll = pubkeys.contains(GROUP_MENTION_ALL_KEY)
        if (isAll) {
            val m = UserNameMentionable(
                "@${getString(R.string.group_select_mention_all_member)} ", GROUP_MENTION_ALL_KEY
            )
            binding.conversationInput.insertMentionWithoutToken(m)
            mentions.add(m)
        } else if (names != null) {
            pubkeys.forEachIndexed { i, pk ->
                val m = UserNameMentionable("@${names.getOrNull(i).orEmpty()} ", pk)
                mentions.add(m)
                binding.conversationInput.insertMentionWithoutToken(m)
            }
        } else {
            val members = if (isGroup())
                viewModel.queryGroupMember(pubkey, pubkeys)?.map { it.name to it.pubkey }
            else
                viewModel.queryUsers(pubkeys)?.map { it.getRealName() to it.pubkey }
            members?.forEach { (name, pk) ->
                val m = UserNameMentionable("@$name ", pk)
                mentions.add(m)
                binding.conversationInput.insertMentionWithoutToken(m)
            }
        }
        showSendBtn(showSendingButton, true)
        binding.conversationInput.requestFocus()
        this.pubkey?.let {
            DraftManager.save(
                it, binding.conversationInput.text, quoteEventId, mentions
            )
        }
    }

    private fun changeVoiceInput(isChecked: Boolean) {
        if (isChannelMuted) {
            return
        }
        binding.conversationVoiceInput.visible(isChecked)
        binding.conversationMoreLayout.gone()
        binding.conversationMoreDivider.gone()
        binding.conversationInput.visible(!isChecked)
        if (binding.conversationQuote.text.trim().isNotEmpty()) {
            binding.conversationQuote.visible(!isChecked)
        }
        binding.conversationVoice.isChecked = isChecked
        checkSendButtonState(isChecked)
    }

    private fun checkSendButtonState(isChecked: Boolean) {
        val currentUser = UserManager.getCurrentUserProfile()
        val showSendingButton = currentUser?.isSendButtonVisible ?: true
        if (showSendingButton) {
            if (isChecked) {
                hideSendButton()
            } else {
                val content = binding.conversationInput.text
                if (!content.isNullOrBlank()) {
                    showSendButton()
                }
            }
        }
    }

    private fun renderTitle(title: String, count: Any?) {
        if (count == null) {
            binding.toolbarTitle.text = title
            return
        }
        val showCount = " ($count)"
        val text = "$title$showCount"
        binding.toolbarTitle.text = text
        binding.toolbarTitle.doOnPreDraw {
            try {
                val layout = binding.toolbarTitle.layout
                if (layout.getEllipsisCount(0) > 0) {
                    layout?.getEllipsisStart(0)?.let { p ->
                        val countLength = showCount.length
                        val end = p - countLength
                        if (end > 0) {
                            val nt = MessageUtil.subString(text, end)
                            binding.toolbarTitle.text = "$nt...$showCount"
                        }
                    }
                }
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    private fun startRecord() {
        activity?.let {
            if (ActivityCompat.checkSelfPermission(
                    it, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                record(voiceTouchEvent)
            } else {
                requestAudioPermissionsLauncher?.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun record(event: MotionEvent?) {
        event?.let { ev ->
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
                return@let
            }
            MessageUtil.checkChannelAnonymous(activity, pubkey) { isClicked ->
                if (isClicked) {
                    return@checkChannelAnonymous
                }
                binding.conversationVoiceInput.text =
                    getString(R.string.audio_message_panel_release_send)
                childFragmentManager.commit(allowStateLoss = true) {
                    voiceFragment =
                        VoiceFragment.newInstance(pubkey, paddingBottom + 60.dp2px(), ev)
                    voiceFragment?.let { f ->
                        replace(R.id.conversation_voice_layout, f)
                        addToBackStack(null)
                    }
                }
                childFragmentManager.setFragmentResultListener(
                    VoiceFragment.REQUEST_KEY, this
                ) { requestKey, result ->
                    if (VoiceFragment.REQUEST_KEY == requestKey) {
                        binding.conversationVoiceInput.text =
                            getString(R.string.audio_message_hold_to_talk)
                        val url = result.getString(VoiceFragment.ARGS_AUDIO_URL)
                        val duration = result.getLong(VoiceFragment.ARGS_AUDIO_DURATION)
                        if (!url.isNullOrEmpty()) {
                            viewModel.uploadFile(File(url), MessageType.VOICE, duration)
                        }
                        voiceFragment = null
                    }
                }
            }
        }
    }

    private fun refreshData() {
        viewModel.loadRefresh()
    }

    private fun loadMoreData() {
        viewModel.loadMore()
    }

    private fun loadMore(isLoadMore: Boolean) {
        this.isLoadMore = isLoadMore
        binding.conversationRefresh.setEnableLoadMore(isLoadMore)
    }

    private fun conversationRecyclerListener() {
        binding.conversationRecycler.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                binding.conversationMoreLayout.gone()
                binding.conversationMoreDivider.gone()
                binding.conversationInput.clearFocus()
            }
            return@setOnTouchListener false
        }
        binding.conversationRecycler.addOnChildAttachStateChangeListener(object :
            RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                val position = binding.conversationRecycler.getChildAdapterPosition(view)
                if (binding.conversationRecycler.scrollState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    addBurnMessage(position)
                }
            }

            override fun onChildViewDetachedFromWindow(view: View) {
            }

        })
        binding.conversationRecycler.addOnScrollListener(object : OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                if (recyclerView.scrollState == RecyclerView.SCROLL_STATE_IDLE) {
                    addBurnMessages()
                }
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (recyclerView.scrollState == RecyclerView.SCROLL_STATE_IDLE) {
                    addBurnMessages()
                }
                val lastVisibleItemPosition =
                    (recyclerView.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                val firstVisibleItemPosition =
                    (recyclerView.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                conversationAdapter?.getModels()?.forEachIndexed { i, item ->
                    if (i == lastVisibleItemPosition && item !is DateConversationMessage) {
                        if (item is IConversationMessage && item.conversation.id == unreadCountPair?.second) {
                            binding.conversationUnreadCount.gone()
                        }
                        return@forEachIndexed
                    } else if (i == firstVisibleItemPosition && item !is DateConversationMessage && item !is QuoteConversationMessage) {
                        binding.conversationDate.text =
                            TimeUtils.messageDate((item as IConversationMessage).conversation.createdAt)
                        if (!isTextSizeExample && binding.conversationDate.text.isNotEmpty()) {
                            binding.conversationDate.visible()
                        } else {
                            binding.conversationDate.gone()
                        }
                    }
                }
            }
        })
        val preloadIndex = 4
        val onBindViewHolderListener = object : OnBindViewHolderListener {
            override fun onBindViewHolder(
                rv: RecyclerView,
                adapter: BindingAdapter,
                holder: BindingAdapter.BindingViewHolder,
                position: Int,
            ) {
                if (rv.scrollState != RecyclerView.SCROLL_STATE_IDLE && (position < preloadIndex)) {
                    if (binding.conversationRefresh.state == RefreshState.None) {
                        binding.conversationRefresh.refresh()
                        isPreLoad = true
                    }
                }
            }
        }
        binding.conversationRecycler.addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (inputFocus) {
                conversationPosition(conversationAdapter?.getRecentPosition())
            }
        }

        binding.conversationRecycler.doOnPreDraw {
            binding.conversationRecycler.postDelayed({
                try {
                    conversationAdapter?.addOnBindViewHolders(onBindViewHolderListener)
                    val manager =
                        (binding.conversationRecycler.layoutManager as LinearLayoutManager)
                    val firstVisibleItemPosition = manager.findFirstVisibleItemPosition()
                    val lastVisibleItemPosition = manager.findLastVisibleItemPosition()
                    val visibleItemCount = lastVisibleItemPosition - firstVisibleItemPosition + 1
                    val count = unreadCountPair?.first ?: 0
                    if (count != 0 && visibleItemCount < count && binding.conversationUnreadCount.isGone) {
                        binding.conversationUnreadCount.visible()
                        binding.conversationUnreadCount.text =
                            "${if (count > 999) "999+" else count} ${getString(R.string.chat_messages)}"
                    } else {
                        binding.conversationUnreadCount.gone()
                    }
                } catch (e: Exception) {
                    L.e(e)
                }

            }, 200)
        }
    }

    /**
     * The header animation started by autoRefreshAnimationOnly() has a bounce, and the state only becomes Refreshing after the bounce ends.
     * If network data returns during the bounce and finishRefresh() is called while state isn't Refreshing yet, the collapse is
     * ignored by SmartRefreshLayout and the spinner gets stuck. When not Refreshing, fall back to a delayed finishRefresh.
     */
    private fun finishRefreshSafely() {
        if (binding.conversationRefresh.state == RefreshState.Refreshing) {
            binding.conversationRefresh.finishRefresh()
        } else {
            // 300 > the default 250ms bounce, ensuring the state is Refreshing when the delayed call fires
            binding.conversationRefresh.finishRefresh(300)
        }
    }

    private fun load(it: UiState.Success<Triple<Int, List<Any>, Int>>) {
        val size = it.data.second.size
        if (it.data.first == viewModel.REFRESH_MESSAGE) {
            if (size != 0) {
                conversationAdapter?.addMore(it.data.second)
                binding.conversationRefresh.finishLoadMore()
            } else {
                binding.conversationRefresh.finishLoadMoreWithNoMoreData()
            }
            if (size < ConversationRepo.DEFAULT_PAGE_SIZE) {
                loadMore(false)
            }
        } else if (it.data.first == viewModel.LOADMORE_MESSAGE) {
            if (isFirstLocalShow && (conversationAdapter?.getModelSize() ?: 0) > 0) {
                conversationAdapter?.clearModels()
            }
            val hasData = (conversationAdapter?.getModelSize() ?: 0) > 0
            if (size != 0) {
                conversationAdapter?.addMore(0, it.data.second)
            }
            finishRefreshSafely()
            if (it.data.third < ConversationRepo.DEFAULT_PAGE_SIZE) {
                isCanRefresh = false
                binding.conversationRefresh.setEnableRefresh(false)
            } else {
                isCanRefresh = true
                binding.conversationRefresh.setEnableRefresh(true)
            }
            if (it.data.second.isNotEmpty()) {
                if (isFirstLocalShow) {//On first load, scroll to the bottom after 100ms so recalculated image/video sizes don't keep it from reaching the bottom
                    lifecycleScope.launch {
                        delay(100.milliseconds)
                        val position = it.data.second.size + (if (hasData) 0 else -1)
                        conversationPosition(position)
                    }
                } else {
                    val position = it.data.second.size + (if (hasData) 0 else -1)
                    conversationPosition(position)
                }
            }
            if (isFirstLocalShow) isFirstLocalShow = false
        } else if (it.data.first == viewModel.FIRST_LOADING_MESSAGE) {
            conversationAdapter?.addMore(0, it.data.second)
            binding.conversationRefresh.finishRefresh()
            if (it.data.second.isNotEmpty()) {
                val position = it.data.second.size - 1
                conversationPosition(position)
            }
        } else {
            binding.conversationRefresh.finishRefresh()
            binding.conversationRefresh.finishLoadMore()
        }
    }

    private var debounceUpdateBurnJob: Job? = null
    private var updateBurnMessages = ArrayList<BurnCountdownMessage>()
    private fun addBurnMessages() {
        val firstVisiblePosition =
            (binding.conversationRecycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        val lastVisiblePosition =
            (binding.conversationRecycler.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
        val burnMessages = arrayListOf<BurnCountdownMessage>()
        conversationAdapter?.getModels()?.forEachIndexed { i, item ->
            if (i in firstVisiblePosition..lastVisiblePosition && item is IConversationMessage && item.conversation.state == MessageSendState.SUCCESS.value && item.conversation.isDisappearing) {
                if (item is FileConversationMessage) {
                    if (item.localPath.isNullOrEmpty() || item.localPath?.startsWith("http") == true) return@forEachIndexed
                }
                if (item is QuoteConversationMessage) {
                    return@forEachIndexed
                }
                val message = BurnCountdownMessage(
                    pubkey ?: "",
                    item.conversation.id ?: "",
                    MossSDK.getTimestamp(),
                    item.conversation.burnAt ?: 0L,
                    item.ttl
                )
                burnMessages.add(message)
                L.d("burnx addBurnMessages: ${message.toJson()}")
            }
        }
        if (burnMessages.isNotEmpty()) {
            BurnCountdownManager.addBurnMessages(burnMessages, true)
        }
    }

    private fun addBurnMessage(position: Int) {
        val burnMessages = arrayListOf<BurnCountdownMessage>()
        val item = conversationAdapter?.getModels()?.get(position)
        item?.let {
            if (item is IConversationMessage && item.conversation.state == MessageSendState.SUCCESS.value && item.conversation.isDisappearing) {
                if (item is FileConversationMessage) {
                    if (item.localPath.isNullOrEmpty() || item.localPath?.startsWith("http") == true) return
                }
                if (item is QuoteConversationMessage) {
                    return
                }
                val message = BurnCountdownMessage(
                    pubkey ?: "",
                    item.conversation.id ?: "",
                    MossSDK.getTimestamp(),
                    item.conversation.burnAt ?: 0L,
                    item.ttl
                )
                burnMessages.add(message)
                L.d("burnx addBurnMessage: ${message.toJson()}")
            }
        }
        if (burnMessages.isNotEmpty()) {
            BurnCountdownManager.addBurnMessages(burnMessages, false)
        }
    }

    private fun initModuleMoreRecycler() {
        activity?.let {
            moduleMoreAdapter = ModuleMoreAdapter(
                it,
                viewModel.isGroup(),
                pubkey,
                binding.conversationMoreRecyclerx,
                object : OnClickListener {
                    override fun invoke(type: String, content: Any) {
                        when (type) {
                            HeaderItem.ALBUM -> {
                                if (content is List<*>) {
                                    content.forEach { m ->
                                        if (m is LocalMedia) {
                                            val path = FileSaver.getLocalMediaPath(m)
                                            if (m.mimeType?.startsWith("video") == true) {
                                                viewModel.uploadFile(File(path), MessageType.VIDEO)
                                            } else {
                                                viewModel.uploadFile(File(path), MessageType.IMAGE)
                                            }
                                        }
                                    }
                                }
                            }

                            HeaderItem.CAMERA -> {
                                if (content is List<*>) {
                                    content.forEach { m ->
                                        if (m is LocalMedia) {
                                            val path = FileSaver.getLocalMediaPath(m)
                                            if (m.mimeType?.startsWith("video") == true) {
                                                viewModel.uploadFile(File(path), MessageType.VIDEO)
                                            } else {
                                                viewModel.uploadFile(File(path), MessageType.IMAGE)
                                            }
                                        }
                                    }
                                }
                            }

                            HeaderItem.CONTACT_CARD -> {
                            }

                            HeaderItem.VOICE_CALL -> {
                                AudioPlayer.stopAudio()
                                if (MossSDK.hasCallingRoom()) {
                                    Toaster.show(R.string.video_call_toast_feature_block)
                                } else {
                                    Router.with(it).host(RouterMap.Call.HOST)
                                        .path(RouterMap.Call.PATH)
                                        .putString(RouterMap.Call.Params.PUBKEY, pubkey).putString(
                                            RouterMap.Call.Params.TYPE, CallType.VOICE.value
                                        )
                                        .putBoolean(
                                            RouterMap.Call.Params.IS_CALLER, true
                                        ).forward()
                                }
                            }

                            HeaderItem.VIDEO_CALL -> {
                                AudioPlayer.stopAudio()
                                if (MossSDK.hasCallingRoom()) {
                                    Toaster.show(R.string.video_call_toast_feature_block)
                                } else {
                                    Router.with(it).host(RouterMap.Call.HOST)
                                        .path(RouterMap.Call.PATH)
                                        .putString(RouterMap.Call.Params.PUBKEY, pubkey).putString(
                                            RouterMap.Call.Params.TYPE, CallType.VIDEO.value
                                        ).putBoolean(
                                            RouterMap.Call.Params.IS_CALLER, true
                                        ).forward()
                                }
                            }

                            HeaderItem.FILE -> {
                                FilePickerManager.pickerFile { triple ->
                                    viewModel.uploadFile(
                                        activity, triple.first, triple.second, triple.third
                                    )
                                }
                            }

                            HeaderItem.GROUP_CALL -> {
                                AudioPlayer.stopAudio()
                                if (currentGroupCall != null && currentGroupCall?.chatId?.isNotEmpty() == true) {
                                    val f = AlertDialogFragment.newInstance(
                                        titleRes = R.string.group_call_join_current_call_desc,
                                        contentRes = null,
                                        negativeRes = io.mosavi.android.base.R.string.universal_cancel_button,
                                        positiveRes = R.string.universal_ok_button
                                    )
                                    activity?.supportFragmentManager?.let { sf ->
                                        f.show(sf, AlertDialogFragment.TAG)
                                        sf.setFragmentResultListener(
                                            AlertDialogFragment.REQUEST_KEY,
                                            this@ConversationFragment
                                        ) { _, bundle ->
                                            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                                                val selectKeys =
                                                    currentGroupCall?.memberStatus?.mapNotNull { m -> m.pubkey }
                                                        ?.toTypedArray()
                                                Router.with(activity).host(RouterMap.Call.HOST)
                                                    .path(RouterMap.Call.Group.PATH).putString(
                                                        RouterMap.Call.Group.Params.GROUP_ID,
                                                        currentGroupCall?.chatId
                                                    ).putBoolean(
                                                        RouterMap.Call.Group.Params.IS_OUTGOING,
                                                        false
                                                    ).putBoolean(
                                                        RouterMap.Call.Group.Params.IS_ACTIVE, true
                                                    ).putStringArray(
                                                        RouterMap.Call.Group.Params.PUBKEYS,
                                                        selectKeys
                                                    ).forward()
                                            }
                                        }
                                    }
                                } else if (MossSDK.hasCallingRoom()) {
                                    Toaster.show(R.string.video_call_toast_feature_block)
                                } else {
                                    // No network is handled uniformly by CallRouteInterceptor (after selecting members, before entering the call page); don't check again here
                                    Router.with(activity).host(RouterMap.Contact.HOST)
                                        .path(RouterMap.Contact.Select.PATH).putInt(
                                            RouterMap.Contact.Select.Params.TYPE,
                                            RouterMap.Contact.Select.Type.SELECT_MULTI
                                        ).putString(
                                            RouterMap.Contact.Select.Params.GROUP_ID, pubkey
                                        ).putString(
                                            RouterMap.Contact.Select.Params.ACTION,
                                            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL
                                        ).forward()
                                }
                            }
                        }
                    }
                })
            moduleMoreAdapter?.models(viewModel.generateModule())
        }
    }

    override fun obtainViewBinding(): FragmentConversationBinding {
        return FragmentConversationBinding.inflate(layoutInflater)
    }

    fun changeTextSize(textSize: Float) {
        conversationAdapter?.changeTextSize(textSize)
    }

    private fun conversationPosition(id: String?, isFirstLoad: Boolean) {
        val position = conversationAdapter?.getModels()
            ?.indexOfFirst { it is IConversationMessage && it !is TempConversationMessage && it.conversation.id == id }
            ?: 0
        if (position == -1) {
            msgId = id
            viewModel.loadLocatedConversations(id, isFirstLoad)
        } else {
            conversationPosition(position)
        }
    }

    private fun conversationPosition(position: Int?) {
        try {
            position?.let {
                val manager = (binding.conversationRecycler.layoutManager as LinearLayoutManager)
                if (isPreLoad) {
                    val p =
                        (binding.conversationRecycler.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
                    val preLoadDist =
                        (binding.conversationRecycler.layoutManager as LinearLayoutManager).findViewByPosition(
                            p
                        )?.top ?: 0
                    manager.scrollToPositionWithOffset(it, preLoadDist.dp2px())
                } else {
                    manager.scrollToPositionWithOffset(it, 0)
                }
                isPreLoad = false
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun clearQuote(key: String) {
        quoteEventId = null
        binding.conversationQuote.clearQuote()
        DraftManager.save(key, binding.conversationInput.text, quoteEventId, mentions)
    }

    fun showQuote(quoteId: String?, c: ConversationItemDto) {
        if (isChannel() && isChannelMuted) {
            Toaster.show(R.string.channel_chat_send_forbidden_all_members_muted)
            return
        }
        binding.conversationInput.requestFocus()
        binding.conversationQuote.showQuote(c)
        quoteEventId = quoteId
        pubkey?.let {
            DraftManager.save(it, binding.conversationInput.text, quoteEventId, mentions)
        }
        changeVoiceInput(false)
        conversationPosition(conversationAdapter?.getRecentPosition())
    }

    fun recall(eventId: String) {
        viewModel.recall(eventId)
    }

    fun addMention(pubkey: String) {
        val currentUser = UserManager.getCurrentUserProfile()
        val showSendingButton = currentUser?.isSendButtonVisible ?: true
        showMentions(arrayOf(pubkey), showSendingButton)
    }

    fun isGroup(): Boolean {
        return viewModel.isGroup()
    }

    fun isChannel(): Boolean {
        return viewModel.isChannel()
    }

    fun hasLeft(): Boolean {
        return hasLeft
    }

    fun hasChannelBlockUserPermission(targetPubkey: String?): Boolean {
        if (targetPubkey.isNullOrEmpty()) return false
        return viewModel.hasChannelBlockUserPermission(targetPubkey)
    }

    override fun onPause() {
        super.onPause()
        BurnCountdownManager.addBurnMessages(listOf(), true)
        MessageWindowManager.release()
        viewModel.updateReadTimeByDB()
        viewModel.updateConversationMark()
    }

    override fun onResume() {
        super.onResume()
        viewModel.updateReadTime()
        lifecycleScope.launch(Dispatchers.IO) {
            delay(200)
            withContext(Dispatchers.Main) {
                addBurnMessages()
                viewModel.onResume()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        MainPageService::class.service(RouterMap.Tab.TAB_HOME)
            ?.removeOnMainBadgeListener(onMainBadgeListener)
        AudioPlayer.stopAudio()
        viewModel.updateReadTime()
    }

}