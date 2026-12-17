package io.mosavi.android.contact.widget

import android.content.Context
import android.text.method.ScrollingMovementMethod
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.contact.R
import io.mosavi.android.contact.add.ApplyFriendActivity
import io.mosavi.android.contact.add.ConfirmFriendActivity
import io.mosavi.android.contact.databinding.LayoutAddFriendShipInfoBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class AddFriendShipInfo(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var binding: LayoutAddFriendShipInfoBinding =
        LayoutAddFriendShipInfoBinding.inflate(LayoutInflater.from(context), this)
    private var publicKey: String? = null

    private var activeBlocked: Boolean = false
    private var passiveBlocked: Boolean = false
    private var viewScope: CoroutineScope? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        viewScope?.cancel()
        viewScope = null
    }

    init {
        binding.tvBtnReply.setOnClickListener {

        }
        binding.tvApplyMsg.movementMethod = ScrollingMovementMethod()
    }

    fun setRequestStatus(
        status: RelationShipState,
        isFromMyRequest: Boolean,
        displayName: String,
        msg: String,
        activeBlocked: Boolean,
        passiveBlocked: Boolean,
    ) {
        this.activeBlocked = activeBlocked
        this.passiveBlocked = passiveBlocked
        when (status) {
            RelationShipState.EXPIRED,
            RelationShipState.APPLY,
                -> {
                binding.llMsgInfo.visible(true)
                binding.tvApplyMsg.text = buildString {
                    append(if (isFromMyRequest) getStr(R.string.chat_single_content_me) else displayName)
                    append(": ")
                    append(msg.ifEmpty { getStr(R.string.chat_single_content_default_greetings) })
                }
                binding.btnState.text = getStr(
                    if (isFromMyRequest) R.string.user_profile_waiting_for_confirm_button else R.string.user_profile_go_confirm
                )
                if (isFromMyRequest) {
                    binding.btnState.isEnabled = false
                } else {
                    binding.btnState.isEnabled = true
                    binding.btnState.setOnSingleClickListener {
                        publicKey?.let { key ->
                            context.startActivity(ConfirmFriendActivity.intent(context, key))
                        }
                    }
                }
            }

            RelationShipState.ACCEPT -> {

            }

            RelationShipState.NONE -> {
                binding.btnState.text = getStr(R.string.user_profile_add_button)
                binding.btnState.setOnSingleClickListener {
                    applyAdd()
                }
            }
        }
    }

    fun setPubKey(pubkey: String?) {
        this.publicKey = pubkey
    }

    private fun applyAdd() {
        viewScope?.launch(Dispatchers.IO) {
            val myPubkey = UserManager.getCurrentUserProfile()?.pubkey
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(myPubkey, publicKey)?.let {
                if (it.deleted) {
                    val isPassiveDeleted =
                        ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                            publicKey, myPubkey
                        )?.deleted
                    if (isPassiveDeleted == true) {
                        withContext(Dispatchers.Main) { add() }
                    } else {
                        publicKey?.let { pk ->
                            val ship = RelationShip().apply {
                                state = RelationShipState.APPLY.value
                                text = ""
                                stateTime = MossSDK.getTimestamp()
                                deleted = false
                                deletedTime = MossSDK.getTimestamp()
                                blocked = it.blocked
                                blockedTime = it.blockedTime
                            }
                            NostrClient.updateFriendShip(pk, ship)
                            DBOperatorManager.updateMetadataExtraInfo(pk) { info ->
                                info.isHide = false
                                info.chatting = true
                            }
                        }
                    }
                    return@launch
                }
            }
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                publicKey, myPubkey
            )?.let { r ->
                if (r.deleted || r.stateTime < TimeUtils.get3DayAgo()) {
                    withContext(Dispatchers.Main) { add() }
                }
            } ?: withContext(Dispatchers.Main) { add() }
        }
    }

    private fun add() {
        publicKey?.let { key ->
            if (activeBlocked) {
                Toaster.show(R.string.user_profile_add_blocked_desc)
            } else if (passiveBlocked) {
                Toaster.show(R.string.send_request_blocked_desc)
            } else {
                context.startActivity(ApplyFriendActivity.intent(context, key))
            }
        }
    }

}