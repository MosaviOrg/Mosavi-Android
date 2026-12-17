package io.mosavi.android.home.conversation.profile

import android.content.Context
import android.content.Intent
import com.drake.brv.BindingAdapter
import com.drake.brv.utils.divider
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.profile.vm.BurnSettingVM
import io.mosavi.android.home.databinding.ActivityBurnSettingBinding
import io.mosavi.android.home.model.BurnCustomTTL
import io.mosavi.android.home.model.BurnTTL
import io.mosavi.android.home.model.BurnTime
import io.mosavi.android.sdk.cache.BurnCache
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.BurnTTLType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class BurnTTLSettingActivity : BaseVMActivity<BurnSettingVM, ActivityBurnSettingBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var burnTTLType = BurnTTLType.DEFAULT.value

    @AttrValueAutowiredAnno
    var ttl = 0L

    @AttrValueAutowiredAnno
    var isGroup = false

    companion object {
        fun intent(
            context: Context, pubkey: String?, isGroup: Boolean, burnTTLType: Int, ttl: Long
        ): Intent {
            return Intents.Builder().setClass(context, BurnTTLSettingActivity::class.java)
                .add("pubkey", pubkey).add("burnTTLType", burnTTLType).add("ttl", ttl)
                .add("isGroup", isGroup).toIntent()
        }
    }

    override fun obtainViewModel(): BurnSettingVM {
        return createViewModel<BurnSettingVM>().value
    }

    override fun obtainViewBinding(): ActivityBurnSettingBinding {
        return ActivityBurnSettingBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        viewModel.load(this)
        binding.burnSettingToolbar.initToolbar(R.string.chat_disappear_msg_generic_name, {
            onBackPressedDispatcher.onBackPressed()
        }, {
            val ship = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                pubkey, UserManager.getCurrentUserProfile()?.pubkey
            )
            if (ship != null && (ship.blocked || ship.deleted)) {
                AlertDialogFragment.newInstance(
                    null,
                    R.string.chat_disappear_msg_relationship_error_popup_content,
                    null,
                    io.mosavi.android.base.R.string.universal_i_got_it_button,
                ).show(supportFragmentManager, AlertDialogFragment.TAG)
                return@initToolbar
            }
            if (NetworkUtils.checkNetworkConnected()) {
                showLoadingDialog()
                viewModel.publishTTL(pubkey, BurnTTLConfig(burnTTLType, ttl), isGroup, {
                    dismissLoadingDialog()
                }, {
                    finish()
                })
            } else {
                Toaster.show(R.string.toast_network_error)
            }
        })
        binding.burnSettingToolbar.setConfirmEnable(true)

        fun itemClick(
            adapter: BindingAdapter, holder: BindingAdapter.BindingViewHolder
        ) {
            val all = adapter.models?.toMutableList()
            all?.forEachIndexed { i, item ->
                if (item is BurnTime) {
                    item.isSelected = false
                }
                all[i] = item
            }
            val m = holder.getModel<Any>()
            if (m is BurnTime) {
                if (m.isSelected) {
                    return
                }
                m.isSelected = true
                ttl = m.ttl
            }
            adapter.notifyDataSetChanged()
        }

        val burnConfig = BurnCache.burnConfig
        val times = mutableListOf<BurnTime>()
        burnConfig.defaultTimes.forEach {
            times.add(
                BurnTTL(
                    it.ttl, ttl == it.ttl && BurnTTLType.valueOfType(
                        burnTTLType
                    ) == BurnTTLType.DEFAULT
                )
            )
        }
        if (times.find { it.isSelected } == null) {
            times.add(BurnCustomTTL(ttl, true))
        } else {
            times.add(BurnCustomTTL(BurnCache.DEFAULT_BURN_TTL))
        }
        val adapter = binding.burnSettingRecycler.linear().divider { setDivider(1) }.setup {
            addType<BurnTTL>(R.layout.recycler_item_burn_normal)
            addType<BurnCustomTTL>(R.layout.recycler_item_burn_custom)
            onBind {
                when (val m = getModel<Any>()) {
                    is BurnTTL -> {
                        val binding =
                            getBinding<io.mosavi.android.home.databinding.RecyclerItemBurnNormalBinding>()
                        val time = TimeUtils.parseTTL(m.ttl)
                        binding.recyclerItemBurnNormalTitle.text = time.third
                        if (m.isSelected) {
                            binding.recyclerItemBurnNormalIcon.visible()
                        } else {
                            binding.recyclerItemBurnNormalIcon.invisible()
                        }
                    }

                    is BurnCustomTTL -> {
                        val binding =
                            getBinding<io.mosavi.android.home.databinding.RecyclerItemBurnCustomBinding>()
                        val time = TimeUtils.parseTTL(m.ttl)
                        binding.recyclerItemBurnCustomTitle.setItem(
                            R.string.chat_disappear_msg_custom_time_picker_title, time.third
                        )
                        if (m.isSelected) {
                            binding.recyclerItemBurnCustomIcon.visible()
                        } else {
                            binding.recyclerItemBurnCustomIcon.invisible()
                        }
                    }
                }
            }
            onClick(R.id.recycler_item_burn_normal) {
                burnTTLType = 1
                itemClick(this@setup, this@onClick)
            }
            onClick(R.id.recycler_item_burn_custom) {
                val fragment = BurnCustomTTLFragment.newInstance(getModel<BurnCustomTTL>().ttl)
                fragment.show(
                    supportFragmentManager, BurnCustomTTLFragment.TAG
                )
                supportFragmentManager.setFragmentResultListener(
                    BurnCustomTTLFragment.REQUEST_KEY, this@BurnTTLSettingActivity
                ) { requestKey, bundle ->
                    itemClick(this@setup, this@onClick)
                    ttl = bundle.getLong(BurnCustomTTLFragment.ARGS_TTL)
                    burnTTLType = 0
                    times.forEach {
                        if (it is BurnCustomTTL) {
                            it.ttl = ttl
                        }
                    }
                    adapter.models = times
                }
            }
        }
        adapter.models = times
    }

}
