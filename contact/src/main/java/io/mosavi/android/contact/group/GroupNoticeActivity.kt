package io.mosavi.android.contact.group

import android.view.inputmethod.InputMethodManager
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.getDimensionPixelOffsetByAttr
import io.mosavi.android.base.util.getScreenHeight
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityGroupNoticeBinding
import io.mosavi.android.contact.group.vm.GroupNoticeVM
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.toolkit.keyboard.getSoftInputHeight
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno


@RouterAnno(
    path = RouterMap.Contact.Group.Notice.PATH,
)
class GroupNoticeActivity : BaseVMActivity<GroupNoticeVM, ActivityGroupNoticeBinding>() {

    @AttrValueAutowiredAnno
    var groupId: String? = null

    @AttrValueAutowiredAnno
    var action: String? = null

    @AttrValueAutowiredAnno
    var chatType: Int? = ConversationRoomType.PRIVATE_GROUP.value

    private val actionEdit = "edit"

    override fun obtainViewModel(): GroupNoticeVM {
        return createViewModel<GroupNoticeVM>().value
    }

    override fun obtainViewBinding(): ActivityGroupNoticeBinding {
        return ActivityGroupNoticeBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        viewModel.load(chatType, groupId) { triple ->
            if (triple.first) {
                if (action == actionEdit || triple.second == null || triple.second?.content?.isEmpty() == true) {
                    val inputParams =
                        binding.groupNoticeInput.layoutParams as ConstraintLayout.LayoutParams
                    val bottom = 40.dp2px()
                    val actionbarSize =
                        getDimensionPixelOffsetByAttr(android.R.attr.actionBarSize)
                    ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
                        val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                        val edge = getEdge(systemBars)
                        v.setPadding(edge.left, edge.top, edge.right, edge.bottom)
                        var inputFullHeight = getScreenHeight()
                        val softInputHeight = getSoftInputHeight()
                        inputFullHeight -= edge.top
                        inputFullHeight -= edge.bottom
                        inputParams.height =
                            inputFullHeight - softInputHeight - actionbarSize.dp2px()
                        inputParams.bottomMargin = bottom
                        binding.groupNoticeInput.layoutParams = inputParams
                        insets
                    }
                    binding.groupNoticeInput.setText(triple.second?.content)
                    binding.groupNoticeInput.setSelection(triple.second?.content?.length ?: 0)
                    binding.noticeEditToolbar.setConfirmEnable(true)
                    binding.noticeEditToolbar.initToolbar(
                        if (chatType == ConversationRoomType.CHANNEL.value) R.string.channel_profile_announcement_entry_label else R.string.group_detail_group_notice,
                        {
                            onBackPressedDispatcher.onBackPressed()
                        },
                        {
                            val content = binding.groupNoticeInput.text.toString().trimEnd()
                            if (chatType == ConversationRoomType.CHANNEL.value) {
                                supportFragmentManager.setFragmentResultListener(
                                    AlertDialogFragment.REQUEST_KEY, this
                                ) { _, bundle ->
                                    if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                                        showLoadingDialog()
                                        viewModel.updateChannelMetadata(groupId, content, {
                                            dismissLoadingDialog()
                                            Toaster.show(it.message)
                                        }, {
                                            finish()
                                        })
                                    }
                                }
                                if (content.isEmpty()) {
                                    // clear dialog
                                    AlertDialogFragment.newInstance(
                                        null,
                                        R.string.channel_profile_announcement_clear_confirm_popup_content,
                                        R.string.universal_cancel_button,
                                        R.string.group_notice_clear_button,
                                        io.mosavi.android.resource.R.color.error_color
                                    ).show(supportFragmentManager, AlertDialogFragment.TAG)
                                } else {
                                    // update dialog
                                    AlertDialogFragment.newInstance(
                                        null,
                                        R.string.channel_profile_announcement_publish_confirm_popup_content,
                                        R.string.universal_cancel_button,
                                        R.string.group_notice_post_button,
                                    ).show(supportFragmentManager, AlertDialogFragment.TAG)
                                }
                            } else {
                                GroupNoticeAlertFragment.newInstance(content.isEmpty())
                                    .show(supportFragmentManager, GroupNoticeAlertFragment.TAG)
                                supportFragmentManager.setFragmentResultListener(
                                    GroupNoticeAlertFragment.REQUEST_KEY, this
                                ) { _, bundle ->
                                    if (bundle.getBoolean(GroupNoticeAlertFragment.IS_DONE)) {
                                        showLoadingDialog()
                                        viewModel.updateGroupNotice(groupId, content, {
                                            dismissLoadingDialog()
                                            Toaster.show(it.message)
                                        }, {
                                            finish()
                                        })
                                    }
                                }
                            }
                        })
                    binding.groupNoticeInput.postDelayed({
                        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                        binding.groupNoticeInput.requestFocus()
                        imm.showSoftInput(binding.groupNoticeInput, InputMethodManager.SHOW_IMPLICIT)
                    }, 200)
                    showEdit(true)
                } else {
                    binding.noticeToolbar.setRightMenu(getString(R.string.universal_edit_button)) {
                        action = actionEdit
                        loadData()
                    }
                    groupNotice(triple)
                }
            } else {
                groupNotice(triple)
            }
        }
    }

    private fun groupNotice(triple: Triple<Boolean, GroupNotice?, UserMetadata?>) {
        if (chatType == ConversationRoomType.PRIVATE_GROUP.value) {
            binding.noticeToolbar.initToolbar(R.string.group_detail_group_notice) {
                onBackPressedDispatcher.onBackPressed()
            }
            binding.groupNoticeEditHint.setText(R.string.group_notice_reject_edit)
        } else if (chatType == ConversationRoomType.CHANNEL.value) {
            binding.noticeToolbar.initToolbar(R.string.channel_profile_announcement_entry_label) {
                onBackPressedDispatcher.onBackPressed()
            }
            binding.groupNoticeEditHint.setText(R.string.channel_profile_announcement_edit_permission_footer_label)
        }
        showEdit(false)
        binding.groupNoticeInput.setText(triple.second?.content)
        binding.groupNoticeUserAvatar.avatar(triple.third?.pubkey, triple.third?.picture)
        binding.groupNoticeUserName.text = triple.third?.getShowName()
        binding.groupNoticeTime.text = TimeUtils.getYYYYMMDDHHmm(triple.second?.createdAt ?: 0)
        binding.groupNoticeEditHint.visible(!triple.first)
    }

    private fun showEdit(isEdit: Boolean) {
        binding.groupNoticeInput.isEnabled = isEdit
        binding.noticeEditToolbar.visible(isEdit)
        binding.noticeToolbar.visible(!isEdit)
        binding.groupNoticeUserAvatar.visible(!isEdit)
        binding.groupNoticeUserName.visible(!isEdit)
        binding.groupNoticeTime.visible(!isEdit)
        binding.groupNoticeEditHint.visible(!isEdit)
        binding.groupNoticeDivider.visible(!isEdit)
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}