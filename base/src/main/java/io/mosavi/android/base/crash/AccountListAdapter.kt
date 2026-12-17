package io.mosavi.android.base.crash

import androidx.core.view.isInvisible
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.R
import io.mosavi.android.base.databinding.ItemAccountBinding
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.ClipboardUtils
import io.mosavi.android.base.util.avatar
import com.hjq.toast.Toaster

class AccountListAdapter(
    private val activity: FragmentActivity,
    recycler: RecyclerView,
) {

    companion object {
        private const val REQUEST_KEY_REVEAL = "crash_reveal_private_key"
        private const val VISIBLE_PREFIX_LENGTH = 4
    }

    /** Pubkeys whose private key the user confirmed to reveal; keys stay masked until then */
    private val revealedPubkeys = mutableSetOf<String>()
    private var pendingRevealPubkey: String? = null

    private val adapter = recycler.linear().setup {
        addType<SimpleUser>(R.layout.item_account)

        onBind {
            when (val model = getModel<Any>()) {
                is SimpleUser -> {
                    with(model) {
                        val binding = getBinding<ItemAccountBinding>()
                        val isRevealed = pubkey in revealedPubkeys
                        binding.textUserName.text = name
                        binding.textUserPrivateKey.text = if (isRevealed) privateKey else maskPrivateKey(privateKey)
                        val imageData = avatar.ifEmpty {
                            io.mosavi.android.resource.R.drawable.ic_avatar_default
                        }
                        binding.imageAvatar.avatar(
                            null,
                            imageData
                        )
                        binding.imageCopy.setContent(privateKey, isSensitive = true)
                        binding.imageCopy.isInvisible = !isRevealed
                    }
                }
            }
        }

        onClick(R.id.account_item) {
            when (val model = getModel<Any>()) {
                is SimpleUser -> {
                    if (model.pubkey in revealedPubkeys) {
                        copyPrivateKey(model)
                    } else {
                        confirmReveal(model)
                    }
                }
            }
        }
    }

    init {
        activity.supportFragmentManager.setFragmentResultListener(REQUEST_KEY_REVEAL, activity) { _, bundle ->
            val pubkey = pendingRevealPubkey ?: return@setFragmentResultListener
            pendingRevealPubkey = null
            if (!bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                return@setFragmentResultListener
            }
            val index = adapter.models?.indexOfFirst { (it as? SimpleUser)?.pubkey == pubkey } ?: -1
            val user = adapter.models?.getOrNull(index) as? SimpleUser ?: return@setFragmentResultListener
            revealedPubkeys += pubkey
            adapter.notifyItemChanged(index)
            copyPrivateKey(user)
        }
    }

    fun setDataList(list: List<SimpleUser>) {
        adapter.models = list
    }

    private fun confirmReveal(user: SimpleUser) {
        pendingRevealPubkey = user.pubkey
        AlertDialogFragment.newInstance(
            titleRes = null,
            contentRes = R.string.sign_up_private_key_description,
            negativeRes = R.string.universal_cancel_button,
            positiveRes = R.string.universal_ok_button,
            requestKey = REQUEST_KEY_REVEAL
        ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
    }

    private fun copyPrivateKey(user: SimpleUser) {
        ClipboardUtils.write(user.privateKey, isSensitive = true)
        Toaster.show(R.string.sign_in_key_newly_variant_copy_account_list_copy_success_toast_android)
    }

    private fun maskPrivateKey(privateKey: String): String {
        if (privateKey.length <= VISIBLE_PREFIX_LENGTH) return privateKey
        return privateKey.take(VISIBLE_PREFIX_LENGTH) + "*".repeat(privateKey.length - VISIBLE_PREFIX_LENGTH)
    }
}
