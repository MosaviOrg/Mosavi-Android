package io.mosavi.android.my.spi

import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import io.mosavi.android.my.profile.GenderFragment
import io.mosavi.android.service_interface.my.GenderService
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [GenderService::class])
class GenderServiceImpl : GenderService {

    override fun showFragment(
        lifecycleOwner: LifecycleOwner,
        manager: FragmentManager,
        gender: String,
        listener: (String?) -> Unit,
    ) {
        val genderFragment = GenderFragment.newInstance(gender)
        genderFragment.show(manager, GenderFragment.TAG)
        val key = GenderFragment.REQUEST_KEY
        manager.setFragmentResultListener(
            key, lifecycleOwner
        ) { requestKey, result ->
            if (requestKey == key) {
                listener.invoke(result.getString(GenderFragment.ARGS_GENDER))
            }
        }
    }

}