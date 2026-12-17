package io.mosavi.android.login.adapter

import android.annotation.SuppressLint
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dealSwitchAccount
import io.mosavi.android.login.R
import io.mosavi.android.login.SwitchAccountActivity
import io.mosavi.android.login.databinding.RecyclerItemAddAccountBinding
import io.mosavi.android.login.databinding.RecyclerItemSwitchAccountBinding
import io.mosavi.android.sdk.model.req.account.User

class SwitchAccountAdapter(
    activity: SwitchAccountActivity,
    recycler: RecyclerView,
    private var isShowClear: Boolean = false
) {

    val adapter = recycler.linear().setup {
        addType<User>(R.layout.recycler_item_switch_account)
        addType<EmptyItem>(R.layout.recycler_item_add_account)

        onBind {
            when (val m = getModel<Any>()) {
                is User -> {
                    val binding = getBinding<RecyclerItemSwitchAccountBinding>()
                    binding.tvUserName.text = m.getShowName()
                    binding.tvUserPubkey.text = m.getNpub()
                    binding.tvAccountOption.dealSwitchAccount(
                        activity, m.isCurrent, isShowClear, io.mosavi.android.resource.R.drawable.btn_clear_account_bg
                    )
                    binding.ivAvatar.avatar(
                        null,
                        m.picture ?: io.mosavi.android.resource.R.drawable.ic_avatar_default
                    )
                }

                is EmptyItem -> {
                    val binding = getBinding<RecyclerItemAddAccountBinding>()
                    if (isShowClear) { // Hide add account
                        binding.accountItem.visibility = View.GONE
                    } else { // Show add account
                        binding.accountItem.visibility = View.VISIBLE
                    }
                }
            }
        }

        onClick(R.id.account_item) {
            when (val m = getModel<Any>()) {
                is User -> {
                    if (!m.isCurrent) { // Only non-current users can be operated on
                        if (isShowClear) { // Show the clear button; tapping prompts to clear the account
                            activity.showClearWarn(m)
                        } else { // Switch account
                            activity.login(m.pubkey,m.secretKey)
                        }
                    }
                }

                is EmptyItem -> {
                    activity.showBottom(models?.size == 6)
                }
            }
        }
    }


    @SuppressLint("NotifyDataSetChanged")
    fun controlShowClear(showClear: Boolean) {
        isShowClear = showClear
        adapter.notifyDataSetChanged()
    }
}