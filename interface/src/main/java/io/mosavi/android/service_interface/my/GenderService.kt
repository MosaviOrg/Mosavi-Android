package io.mosavi.android.service_interface.my

import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner

interface GenderService {

    fun showFragment(
        lifecycleOwner: LifecycleOwner,
        manager: FragmentManager,
        gender: String,
        listener: (String?) -> Unit,
    )

}