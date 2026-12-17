package io.mosavi.android.service_interface.contact

import androidx.fragment.app.DialogFragment

interface SelectContactService {

    fun getFragment(
        groupId: String?,
        sourcePubkey: String,
        targetPubkey: String,
        isShareGroup: Boolean
    ): DialogFragment

    fun addOnDismissListener(listener: OnSelectContactDismissListener)

    fun onDestroy()
}