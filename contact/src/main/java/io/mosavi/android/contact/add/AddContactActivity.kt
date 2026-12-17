package io.mosavi.android.contact.add

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityAddContactBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.search.SearchActivity
import io.mosavi.android.toolkit.qr.QRCodeActivity
import io.mosavi.android.toolkit.qr.QRScanActivity
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.RouterAnno

@RouterAnno(path = RouterMap.Contact.Add.PATH)
class AddContactActivity : BaseActivity<ActivityAddContactBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, AddContactActivity::class.java).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.addContactToolbar.initToolbar(R.string.add_contacts_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.addContactSearch.setHint(R.string.contacts_search_bar_desc)
        binding.addContactSearch.setOnClickListener {
            startActivity(SearchActivity.intentByContactAdd(this))
        }
        UserManager.getCurrentUserProfile()?.let {
            binding.addContactPubkey.text =
                "${getString(R.string.contact_tab_my_pubkey)}: ${it.getNpub()}"
            binding.addContactPubkeyCopy.setContent(
                it.getNpub(),
                io.mosavi.android.resource.R.drawable.ic_add_contact_copy
            )
        }
        binding.addContactScan.setItem(
            R.string.contact_tab_scan_qr_code,
            "",
            io.mosavi.android.resource.R.drawable.ic_qrcode
        )
        val pv = 8.dp2px()
        val ph = 16.dp2px()
        binding.addContactQrCode.setOnClickListener {
            startActivity(QRCodeActivity.intent(this, QRCodeActivity.EXTRA_TYPE_USER))
        }
        binding.addContactScan.setPadding(ph, pv, ph, pv)
        binding.addContactScan.setOnClickListener {
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
                return@setOnClickListener
            }
            startActivity(QRScanActivity.intent(this))
        }

    }

    override fun obtainViewBinding(): ActivityAddContactBinding {
        return ActivityAddContactBinding.inflate(layoutInflater)
    }

}