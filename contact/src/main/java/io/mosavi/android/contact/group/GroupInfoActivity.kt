package io.mosavi.android.contact.group

import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup.MarginLayoutParams
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.spannable.addSpan
import com.drake.spannable.movement.ClickableMovementMethod
import com.drake.spannable.setSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.ktx.isForbiddenNameBlocked
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.nameFilters
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityCreateGroupBinding
import io.mosavi.android.contact.group.vm.GroupInfoVM
import io.mosavi.android.contact.util.ActivityUtils
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.media_preview.SelectPhotoBottomSheetFragment
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@RouterAnno(
    path = RouterMap.Contact.Group.Info.PATH, interceptorNames = [RouterCheckInterceptor.GROUP_INFO]
)
open class GroupInfoActivity : BaseVMActivity<GroupInfoVM, ActivityCreateGroupBinding>() {

    @AttrValueAutowiredAnno
    open var pubkeys = arrayOf<String>()

    @AttrValueAutowiredAnno
    open var groupId: String? = null

    @AttrValueAutowiredAnno
    open var action: String? = null

    @AttrValueAutowiredAnno
    open var name: String? = null

    @AttrValueAutowiredAnno
    open var picture: String? = null

    @AttrValueAutowiredAnno
    open var createdAt: Long = 0

    @AttrValueAutowiredAnno
    open var sig: String? = null

    @AttrValueAutowiredAnno
    open var sharedPubkey: String? = null

    @AttrValueAutowiredAnno
    open var version: String? = null

    companion object {
        fun intentByCreate(
            context: Context,
            pubkeys: Array<String>?,
        ): Intent {
            return Intents.Builder().setClass(context, GroupInfoActivity::class.java)
                .add("pubkeys", pubkeys).add(
                    RouterMap.Contact.Group.Info.Params.ACTION,
                    RouterMap.Contact.Group.Info.Action.CREATE
                ).toIntent()
        }
    }

    override fun obtainViewModel(): GroupInfoVM {
        return createViewModel<GroupInfoVM>().value
    }

    override fun loadData() {
        ActivityUtils.add(this)
        viewModel.load(this, groupId) {
            Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
            dismissLoadingDialog()
        }
        binding.createGroupToolbar.initToolbar("", false) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.createGroupName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {

            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val e = s.toString().trim().isNotEmpty()
                binding.groupInfoConfirm.isEnabled = e
            }

            override fun afterTextChanged(s: Editable?) {
                if (s.toString().trim().isEmpty()) {
                    s?.clear()
                }
            }
        })
        binding.createGroupNameLabel.text = "${getStr(R.string.group_edit_info_group_name)}*"
        var canEditGroup = false
        var editGroupPicture: String? = null
        if (isEditGroupName()) binding.createGroupAvatar.isEnabled = false
        val avatarResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    result.data?.getStringExtra(AvatarPreviewActivity.ARGS_URL)?.let {
                        picture = it
                        val localAvatar = FileCacheManager.getLocalPath(it)
                            ?.let(::File)?.takeIf { file -> file.exists() && file.length() > 0 }
                        binding.createGroupAvatar.avatarGroup(localAvatar ?: it)
                    }
                }
            }
        binding.createGroupAvatar.setOnClickListener {
            if (isEditGroupName()) {
                avatarResult.launch(
                    AvatarPreviewActivity.intent(
                        context = this,
                        url = (picture ?: editGroupPicture)
                            ?.takeIf(String::isNotBlank)
                            ?: "android.resource://$packageName/" +
                            io.mosavi.android.resource.R.drawable.ic_save_default_group,
                        isSelf = canEditGroup,
                        showMoreMenu = canEditGroup,
                    )
                )
                return@setOnClickListener
            }
            val selectPhotoBottomSheetFragment = SelectPhotoBottomSheetFragment.newInstance(
                saveImgUrl = "", fileCompressMaxSize = 1000, isCropImage = true
            )
            selectPhotoBottomSheetFragment.show(
                supportFragmentManager, SelectPhotoBottomSheetFragment.TAG
            )
            supportFragmentManager.setFragmentResultListener(
                SelectPhotoBottomSheetFragment.REQUEST_KEY, this@GroupInfoActivity
            ) { requestKey, result ->
                if (requestKey == SelectPhotoBottomSheetFragment.REQUEST_KEY) {
                    result.getStringArrayList(SelectPhotoBottomSheetFragment.ARGS_FILE_PATHS)?.let {
                        lifecycleScope.launch {
                            viewModel.uploadFile(File(it[0]))
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiAvatarSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            picture = it.data
                            // Show a just-uploaded group avatar instantly via the local file mapping instead of a cold load from the URL
                            val localAvatar = FileCacheManager.getLocalPath(it.data)
                                ?.let(::File)?.takeIf { f -> f.exists() && f.length() > 0 }
                            binding.createGroupAvatar.avatarGroup(localAvatar ?: it.data)
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }
        binding.groupInfoGroupName.nameFilters()
        binding.createGroupName.nameFilters()
        if (isCreate()) {
            binding.groupApprovalLayout.visible()
            binding.createGroupAvatar.avatarGroup(io.mosavi.android.resource.R.drawable.ic_default_group)
            binding.groupInfoConfirm.isEnabled = false
            binding.groupInfoConfirm.setText(R.string.group_create_button)
            binding.createGroupTitle.setText(R.string.group_create_title)
            binding.createGroupAvatar.visible()
            binding.groupInfoLayout.gone()
            binding.createGroupNameLayout.visible()
            binding.groupInfoDesc.gone()
        } else if (isEditGroupName()) {
            binding.createGroupAvatar.visible()
            binding.groupInfoLayout.gone()
            binding.createGroupNameLayout.visible()
            binding.groupInfoDesc.gone()
            binding.createGroupTitle.setText(R.string.group_edit_info_title)
            binding.groupApprovalLayout.gone()
            binding.groupInfoConfirm.gone()
            binding.createGroupName.isEnabled = false
            lifecycleScope.launch {
                val (meta, member) = runCatching {
                    withContext(Dispatchers.IO) {
                        viewModel.getGroupMeta(groupId) to viewModel.getGroupMemberDto(groupId)
                    }
                }.getOrElse {
                    binding.createGroupAvatar.isEnabled = true
                    return@launch
                }
                editGroupPicture = meta?.picture
                canEditGroup = member != null && member.pubkey?.isNotEmpty() == true &&
                        GroupMemberRole.valueOf(member.role) != GroupMemberRole.NORMAL
                // Only admins/the owner can edit group info; regular members, or when the member can't be found, get read-only
                if (canEditGroup) {
                    binding.groupInfoConfirm.visible()
                    binding.groupInfoConfirm.setText(R.string.universal_done_button)
                    binding.createGroupName.isEnabled = true
                } else {
                    binding.createGroupAvatar.foreground = null
                }
                binding.createGroupName.setText(meta?.name)
                binding.createGroupAvatar.avatarGroup(meta?.picture)
                binding.createGroupAvatar.isEnabled = true
            }
        } else if (isEditGroupRemark()) {
            binding.groupInfoConfirm.isEnabled = true
            binding.groupInfoConfirm.setText(R.string.universal_done_button)
            binding.groupInfoLayout.visible()
            binding.createGroupNameLayout.gone()
            binding.groupInfoDesc.visible()
            binding.createGroupAvatar.gone()
            binding.createGroupTitle.setText(R.string.group_remark_title)
            binding.groupInfoDesc.setText(R.string.group_remark_desc)
            val meta = viewModel.getGroupMeta(groupId)
            binding.groupInfoAvatar.avatarGroup(meta?.picture)
            binding.groupInfoGroupName.setText(meta?.remark)
            binding.groupInfoOriginGroupName.visible()
            binding.groupInfoOriginGroupName.setText(R.string.group_edit_info_group_name)
            binding.groupInfoOriginGroupName.append(": ${meta?.name}")
            binding.groupInfoOriginGroupName.movementMethod = ClickableMovementMethod.getInstance()
            binding.groupInfoOriginGroupName.append(
                " ".addSpan(getStr(R.string.group_edit_info_group_input))
                    .setSpan(HighlightSpan(getColor(io.mosavi.android.resource.R.color.friend_color3)) {
                        binding.groupInfoGroupName.setText(meta?.name)
                    })
            )
        } else if (isEditGroupAlias()) {
            binding.groupInfoConfirm.setText(R.string.universal_done_button)
            binding.createGroupAvatar.visible()
            binding.groupInfoLayout.visible()
            binding.createGroupNameLayout.gone()
            binding.groupInfoDesc.visible()
            binding.createGroupAvatar.gone()
            val member = viewModel.getGroupMemberDto(groupId)
            binding.groupInfoAvatar.avatar(null, member?.picture)
            binding.groupInfoGroupName.setText(member?.name)
            binding.createGroupTitle.setText(R.string.group_alias_in_group_title)
            binding.groupInfoDesc.setText(R.string.group_alias_in_group_desc)
        } else if (isEditChannelRemark()) {
            binding.groupInfoConfirm.isEnabled = true
            binding.groupInfoConfirm.setText(R.string.universal_done_button)
            binding.groupInfoLayout.visible()
            binding.createGroupNameLayout.gone()
            binding.groupInfoDesc.visible()
            binding.createGroupAvatar.gone()
            binding.createGroupTitle.setText(R.string.group_remark_title)
            binding.groupInfoDesc.setText(R.string.channel_profile_remark_visible_only_to_you_tip)
            val meta = viewModel.getChannelMeta(groupId)
            binding.groupInfoAvatar.avatarChannel(meta?.picture)
            binding.groupInfoGroupName.setText(meta?.remark)
            binding.groupInfoOriginGroupName.visible()
            binding.groupInfoOriginGroupName.setText(R.string.channel_create_channel_name_input_label)
            binding.groupInfoOriginGroupName.append(": ${meta?.name}")
            binding.groupInfoOriginGroupName.movementMethod = ClickableMovementMethod.getInstance()
            binding.groupInfoOriginGroupName.append(
                " ".addSpan(getStr(R.string.group_edit_info_group_input))
                    .setSpan(HighlightSpan(getColor(io.mosavi.android.resource.R.color.friend_color3)) {
                        binding.groupInfoGroupName.setText(meta?.name)
                    })
            )
        } else if (isEditChannelAlias()) {
            binding.groupInfoConfirm.setText(R.string.universal_done_button)
            binding.createGroupAvatar.visible()
            binding.groupInfoLayout.visible()
            binding.createGroupNameLayout.gone()
            binding.groupInfoDesc.visible()
            binding.createGroupAvatar.gone()
            val member = viewModel.getChannelMemberDto(groupId)
            binding.groupInfoAvatar.avatarGroup(member?.picture)
            binding.groupInfoGroupName.setText(member?.name)
            binding.createGroupTitle.setText(R.string.channel_profile_my_nickname_entry_label)
            binding.groupInfoDesc.setText(R.string.channel_profile_my_nickname_visibility_tip)
        } else {
            binding.createGroupName.setText(name)
            binding.createGroupNameLayout.visible()
            binding.createGroupAvatar.visible()
            binding.groupInfoConfirm.setText(R.string.group_join_request_check_join_button)
            binding.groupJoinLayout.visible()
            binding.groupJoinName.text = name
            binding.groupJoinAvatar.avatarGroup(picture)
            binding.groupJoinOk.setText(R.string.group_join_request_check_join_button)
            binding.groupJoinOk.setTextColor(getColor(io.mosavi.android.resource.R.color.white_1))
            binding.groupJoinOk.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_positive_btn)
            binding.groupJoinOk.setOnClickListener {
                viewModel.joinGroup(groupId, version, createdAt, sharedPubkey, sig)
            }

            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.joinApplyState.collect {
                        when (it) {
                            is UiState.Loading -> {
                                showLoadingDialog()
                            }

                            is UiState.Success -> {
                                dismissLoadingDialog()
                                val data = it.data
                                when (data.state) {
                                    viewModel.stateApplied -> {
                                        Toaster.show(R.string.group_join_request_check_sent_toast)
                                        finish()
                                    }

                                    viewModel.statePending -> {
                                        viewModel.uploadJoinKey(
                                            groupId, data.genkey, data.versionNumber
                                        )
                                    }

                                    viewModel.stateJoined -> {
                                        viewModel.immediateOpenConversation(this@GroupInfoActivity)
                                    }
                                }
                            }

                            is UiState.Error -> {
                                if (it.e is ApiError.GroupJoinRequestExpiredError || it.e is ApiError.GroupJoinMembersLimitError) {
                                    rejectView(it.e.message ?: "")
                                } else {
                                    rejectView(getStr(R.string.universal_fallback_action_failed_with_error_code_tip) + it.e.code)
                                }
                                dismissLoadingDialog()
                            }

                            is UiState.Default -> {}

                        }
                    }
                }
            }
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.uploadJoinKeyState.collect {
                        when (it) {
                            is UiState.Loading -> {
                                showLoadingDialog()
                            }

                            is UiState.Success -> {
                                viewModel.immediateOpenConversation(this@GroupInfoActivity)
                            }

                            is UiState.Error -> {
                                dismissLoadingDialog()
                                Toaster.show(it.e.message)
                            }

                            is UiState.Default -> {}

                        }
                    }
                }
            }
        }
        binding.groupInfoConfirm.setOnSingleClickListener {
            if (isCreate()) {
                val name = binding.createGroupName.text.toString().trim()
                if (name.isForbiddenNameBlocked()) {
                    return@setOnSingleClickListener
                }
                showLoadingDialog(false)
                viewModel.createGroup(
                    this, name, picture, pubkeys, binding.groupApproval.isChecked, {
                        Toaster.show(it.message)
                        dismissLoadingDialog()
                    })
            } else if (isEditGroupName()) {
                val name = binding.createGroupName.text.toString().trim()
                if (name.isForbiddenNameBlocked()) {
                    return@setOnSingleClickListener
                }
                showLoadingDialog()
                viewModel.updateGroupInfo(groupId, picture, name, { dismissLoadingDialog() }, {
                    runOnUiThread {
                        onBackPressedDispatcher.onBackPressed()
                    }
                })
            } else if (isEditGroupRemark()) {
                showLoadingDialog()
                viewModel.updateGroupRemark(groupId, binding.groupInfoGroupName.text.toString())
                onBackPressedDispatcher.onBackPressed()
            } else if (isEditGroupAlias()) {
                val alias = binding.groupInfoGroupName.text.toString()
                if (alias.isForbiddenNameBlocked()) {
                    return@setOnSingleClickListener
                }
                showLoadingDialog()
                viewModel.updateGroupAlias(groupId, alias, {
                    dismissLoadingDialog()
                    Toaster.show(it.message)
                }, {
                    finish()
                })
            } else if (isEditChannelRemark()) {
                showLoadingDialog()
                viewModel.updateGroupRemark(groupId, binding.groupInfoGroupName.text.toString())
                onBackPressedDispatcher.onBackPressed()
            } else if (isEditChannelAlias()) {
                val alias = binding.groupInfoGroupName.text.toString()
                if (alias.isForbiddenNameBlocked()) {
                    return@setOnSingleClickListener
                }
                showLoadingDialog()
                viewModel.updateChannelMyAlias(groupId, alias, {
                    dismissLoadingDialog()
                    Toaster.show(it.message)
                }, {
                    val me = UserManager.getCurrentUserProfile()?.pubkey
                    val channelId = groupId
                    if (me?.isNotEmpty() == true && channelId?.isNotEmpty() == true) {
                        ChannelMemberRepo.instance.updateAlias(channelId, me, alias)
                    }
                    finish()
                })
            }
        }
    }

    private fun rejectView(reason: String) {
        binding.createGroupAvatar.gone()
        binding.createGroupName.gone()
        binding.groupInfoGroupName.gone()
        binding.groupJoinAvatar.avatarGroup(io.mosavi.android.resource.R.drawable.ic_group_join_warning)
        binding.groupJoinName.text = reason
        binding.groupJoinOk.setTextColor(getColor(io.mosavi.android.resource.R.color.brand_7))
        binding.groupJoinOk.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_negative_btn)
        binding.groupJoinOk.setText(R.string.universal_ok_button)
        binding.groupJoinOk.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun isCreate(): Boolean {
        return action == RouterMap.Contact.Group.Info.Action.CREATE
    }

    private fun isEditGroupName(): Boolean {
        return action == RouterMap.Contact.Group.Info.Action.UPDATE_NAME
    }

    private fun isEditGroupRemark(): Boolean {
        return action == RouterMap.Contact.Group.Info.Action.UPDATE_REMARK
    }

    private fun isEditGroupAlias(): Boolean {
        return action == RouterMap.Contact.Group.Info.Action.UPDATE_ALIAS
    }

    private fun isJoin(): Boolean {
        return createdAt > 0 || action == RouterMap.Contact.Group.Info.Action.JOIN
    }

    private fun isEditChannelRemark(): Boolean {
        return action == RouterMap.Contact.Group.Info.Action.CHANNEL_UPDATE_REMARK
    }

    private fun isEditChannelAlias(): Boolean {
        return action == RouterMap.Contact.Group.Info.Action.CHANNEL_UPDATE_ALIAS
    }

    override fun onDestroy() {
        super.onDestroy()
        ActivityUtils.remove(this)
    }

    override fun obtainViewBinding(): ActivityCreateGroupBinding {
        return ActivityCreateGroupBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.createGroupToolbar.updateLayoutParams<MarginLayoutParams> {
            topMargin = systemBars.top
        }
        binding.groupInfoConfirm.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = systemBars.bottom + 32.dp2px()
        }
        return Insets.of(0, 0, 0, 0)
    }

    override fun canTouchHideInput(): Boolean {
        return false
    }

}
