package io.mosavi.android.base.crash

import android.os.Bundle
import android.view.WindowManager
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.databinding.ActivityCrashBinding
import io.mosavi.android.base.ktx.addBackPressedCallback
import io.mosavi.android.base.ktx.getParcelableArrayListExtraOrEmpty
import io.mosavi.android.sdk.kv.UserSecretStore
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils

class CrashActivity : BaseActivity<ActivityCrashBinding>() {
    companion object {
        const val KEY_USER_LIST = "user_list"
    }

    override fun obtainViewBinding(): ActivityCrashBinding {
        return ActivityCrashBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Shows private keys: keep them out of screenshots, screen recordings and the recents thumbnail
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        addBackPressedCallback(finishActivity = false)

        binding.imageClose.setOnClickListener {
            finish()
        }

        val userList = intent.getParcelableArrayListExtraOrEmpty<SimpleUser>(KEY_USER_LIST)
        userList.forEach { user ->
            user.privateKey = UserSecretStore.get(this, user.pubkey)?.let(EncodingUtils::hexToNsec).orEmpty()
        }
        val accountListAdapter = AccountListAdapter(this, binding.recyclerView)
        accountListAdapter.setDataList(userList)
    }
}