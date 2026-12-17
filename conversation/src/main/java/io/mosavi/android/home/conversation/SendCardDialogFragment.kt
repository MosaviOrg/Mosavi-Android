package io.mosavi.android.home.conversation

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.FragmentSendContactBinding
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.SchnorrUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.ShareGroup
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import io.mosavi.android.sdk.util.toJson
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import fr.acinq.secp256k1.Hex
import kotlinx.coroutines.launch

class SendCardDialogFragment : BaseDialogFragment<FragmentSendContactBinding>() {

    @AttrValueAutowiredAnno
    var sourcePubkey: String? = null

    @AttrValueAutowiredAnno
    var targetPubkey: String? = null

    @AttrValueAutowiredAnno
    var groupId: String? = null

    @AttrValueAutowiredAnno
    var isShareGroup: Boolean = false

    private var listener: OnDismissListener? = null

    private var isSend = false

    companion object {
        const val TAG = "SendContactDialogFragment"
        fun newInstanceByContact(sourceKey: String, targetKey: String): SendCardDialogFragment {
            return SendCardDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("sourcePubkey", sourceKey)
                    putString("targetPubkey", targetKey)
                }
            }
        }

        fun newInstanceByGroup(
            groupId: String, targetKey: String,
        ): SendCardDialogFragment {
            return SendCardDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("groupId", groupId)
                    putString("targetPubkey", targetKey)
                }
            }
        }

        fun newInstanceByShareGroup(
            sourceKey: String, targetKey: String, groupId: String
        ): SendCardDialogFragment {
            return SendCardDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("sourcePubkey", sourceKey)
                    putString("targetPubkey", targetKey)
                    putString("groupId", groupId)
                    putBoolean("isShareGroup", true)
                }
            }
        }
    }

    fun setOnDismissListener(listener: OnDismissListener) {
        this.listener = listener
    }

    override fun obtainViewBinding(): FragmentSendContactBinding {
        return FragmentSendContactBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.setCanceledOnTouchOutside(false)
        groupId?.let { gid ->
            lifecycleScope.launch {
                GroupMetadataRepo.instance.querySync(gid)?.let {
                    if (isShareGroup) {
                        binding.sendContactTargetName.text =
                            "[${getString(R.string.message_tag_group_card)}] ${it.name}"
                    } else {
                        binding.sendContactAvatar.avatarGroup(it.picture)
                        binding.sendContactSourceName.text = it.name
                    }
                }
                targetPubkey?.let { tp ->
                    ContactRepo.instance.queryAsync(tp).catchDBException {
                        L.d(it)
                    }.collect {
                        if (isShareGroup) {
                            binding.sendContactAvatar.avatar(it.pubkey, it.picture)
                            binding.sendContactSourceName.text = it.getShowName()
                        } else {
                            binding.sendContactTargetName.text =
                                "[${getString(R.string.message_tag_contact)}] ${it.name}"
                        }
                    }
                }
            }

        } ?: run {
            sourcePubkey?.let {
                lifecycleScope.launch {
                    ContactRepo.instance.queryAsync(it).catchDBException {
                        L.d(it)
                    }.collect {
                        binding.sendContactAvatar.avatar(it.pubkey, it.picture)
                        binding.sendContactSourceName.text = it.getShowName()
                    }
                    ChannelMetadataRepo.instance.query(it)?.let { ch ->
                        binding.sendContactAvatar.avatarChannel(ch.picture)
                        binding.sendContactSourceName.text = ch.channelName()
                    }
                }
            }
            targetPubkey?.let {
                lifecycleScope.launch {
                    ContactRepo.instance.queryAsync(it).catchDBException {
                        L.d(it)
                    }.collect {
                        binding.sendContactTargetName.text =
                            "[${getString(R.string.message_tag_contact)}] ${it.getRealName()}"
                    }
                }
            }
        }
        binding.sendContactCancel.setOnClickListener {
            dismiss()
        }
        binding.sendContactConfirm.setOnClickListener { v ->
            var relationship: ContactRelationship? = null
            val content = binding.sendContactInput.text.toString()
            var pubkey = ""
            groupId?.let { gId ->
                val gm = GroupMetadataRepo.instance.querySync(gId)
                if (arguments?.getBoolean("isShareGroup") == true) {
                    groupId = null
                    val u = UserManager.getCurrentUserProfile()
                    u ?: return@setOnClickListener
                    val crt = MossSDK.getTimestamp()
                    val version = GroupMetadataRepo.instance.querySync(gm?.id)?.version
                    val sig = SchnorrUtils.sign(
                        Sha256Utils.digest((gId + crt + version).toByteArray()),
                        Hex.decode(u.secretKey)
                    ).toHexString()
                    val shareGroup = ShareGroup(
                        gm?.name,
                        gm?.id,
                        gm?.picture,
                        crt,
                        u.pubkey,
                        sig,
                        version
                    )
                    targetPubkey?.let {
                        relationship = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                            UserManager.getCurrentUserProfile()?.pubkey, it
                        )
                        pubkey = it
                        sendMessage(
                            groupId,
                            pubkey,
                            shareGroup.toJson(),
                            MessageType.GROUP_CARD,
                            relationship
                        )
                    }
                } else {
                    sendMessage(
                        groupId,
                        null,
                        EncodingUtils.npubToNostrUri(targetPubkey),
                        MessageType.CONTACT_CARD,
                        null
                    )
                }
            } ?: run {
                sourcePubkey?.let {
                    relationship = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                        it, UserManager.getCurrentUserProfile()?.pubkey
                    )
                    pubkey = it
                    sendMessage(
                        null,
                        pubkey,
                        EncodingUtils.npubToNostrUri(targetPubkey),
                        MessageType.CONTACT_CARD,
                        relationship
                    )
                }
            }
            isSend = true
            if (content.isNotEmpty()) {
                v.postDelayed({
                    sendMessage(
                        groupId, pubkey, content, MessageType.TEXT, relationship
                    )
                    dismiss()
                }, 200)
            } else {
                dismiss()
            }
        }
    }

    override fun dismiss() {
        super.dismiss()
        listener?.onDismiss(isSend)
        if (isSend) {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
    }

    private fun sendMessage(
        groupId: String?,
        pubkey: String?,
        content: String,
        msgType: MessageType,
        relationship: ContactRelationship?
    ) {
        if (groupId.isNullOrEmpty()) {
            pubkey ?: return
            ChannelMetadataRepo.instance.query(pubkey)?.let { ch ->
                ConversationUtils.sendMessageByChannel(
                    ch.id, content, msgType, null, null
                )
            } ?: run {
                ConversationUtils.sendMessageByPrivate(
                    pubkey, content, msgType, null, null, null, relationship
                )
            }
        } else {
            val groupKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.pubkey
            groupKey ?: return
            ConversationUtils.sendMessageByGroup(
                groupId, groupKey, content, msgType, null
            )
        }
    }

    interface OnDismissListener {
        fun onDismiss(isSend: Boolean)
    }
}