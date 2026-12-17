package io.mosavi.android.home.spi

import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.home.conversation.SendCardDialogFragment
import io.mosavi.android.service_interface.contact.OnSelectContactDismissListener
import io.mosavi.android.service_interface.contact.SelectContactService
import com.xiaojinzi.component.anno.ServiceAnno
import kotlinx.coroutines.launch

@ServiceAnno(value = [SelectContactService::class])
class SelectContactServiceImpl : SelectContactService {

    private var fragment: SendCardDialogFragment? = null

    private var listeners = mutableListOf<OnSelectContactDismissListener>()

    override fun getFragment(
        groupId: String?, sourcePubkey: String, targetPubkey: String, isShareGroup: Boolean
    ): DialogFragment {
        fragment = groupId?.let {
            if (isShareGroup) SendCardDialogFragment.newInstanceByShareGroup(
                sourcePubkey, targetPubkey, it
            ) else SendCardDialogFragment.newInstanceByGroup(
                it, targetPubkey
            )
        } ?: run {
            SendCardDialogFragment.newInstanceByContact(
                sourcePubkey, targetPubkey
            )
        }
        fragment?.lifecycleScope?.launch {
            fragment?.activity?.repeatOnLifecycle(Lifecycle.State.CREATED) {
                fragment?.dialog?.setOnDismissListener { onDestroy() }
            }
        }
        fragment?.setOnDismissListener(object : SendCardDialogFragment.OnDismissListener {
            override fun onDismiss(isSend: Boolean) {
                listeners.forEach { l ->
                    l.onDismiss(isSend)
                }
                onDestroy()
            }
        })
        return fragment!!
    }

    override fun addOnDismissListener(listener: OnSelectContactDismissListener) {
        listeners.add(listener)
    }

    override fun onDestroy() {
        fragment?.onDestroy()
        fragment = null
        listeners.clear()
    }
}