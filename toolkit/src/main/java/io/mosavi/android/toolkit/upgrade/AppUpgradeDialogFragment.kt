package io.mosavi.android.toolkit.upgrade

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.gone
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.res.AppUpgrade
import io.mosavi.android.base.util.GmsUtils
import io.mosavi.android.toolkit.databinding.FragmentAppUpgradeDialogBinding
import io.mosavi.android.toolkit.web.util.ChromeUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class AppUpgradeDialogFragment : BaseDialogFragment<FragmentAppUpgradeDialogBinding>() {

    @AttrValueAutowiredAnno
    var appUpgrade: AppUpgrade? = null

    @AttrValueAutowiredAnno
    var isIgnoreForceUpdate: Boolean = false

    @AttrValueAutowiredAnno
    var title: String? = null

    @AttrValueAutowiredAnno
    var content: String? = null

    companion object {
        const val TAG = "AppUpgradeDialogFragment"

        fun newInstance(
            appUpgrade: AppUpgrade,
            isIgnoreForceUpdate: Boolean = false,
            title: String? = null,
            content: String? = null
        ): AppUpgradeDialogFragment? {
            if (appUpgrade.version.isNullOrEmpty() || appUpgrade.apkUrl.isNullOrEmpty()) {
                return null
            }
            return AppUpgradeDialogFragment().apply {
                arguments = Bundle().apply {
                    putParcelable("appUpgrade", appUpgrade)
                    putBoolean("isIgnoreForceUpdate", isIgnoreForceUpdate)
                    putString("title", title)
                    putString("content", content)
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentAppUpgradeDialogBinding {
        return FragmentAppUpgradeDialogBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        appUpgrade?.let { update ->
            if (!isIgnoreForceUpdate && update.forcedUpdate == true) { // Whether it's a forced update
                dialog?.setCanceledOnTouchOutside(false)
                dialog?.setCancelable(false)
                binding.appUpgradeCancel.gone()
                binding.dialogBottomDivider.gone()
            }
            binding.appUpgradeTitle.text =
                if (title.isNullOrEmpty()) update.noticeTitle else title
            if (content.isNullOrEmpty()) {
                var contentStr = ""
                update.noticeContent?.forEach {
                    contentStr += "$it\n"
                }
                binding.appUpgradeDialogContent.text = contentStr
            } else {
                binding.appUpgradeDialogContent.text = content
            }
            binding.appUpgradeCancel.setOnClickListener {
                dismiss()
            }
            binding.appUpgradeConfirm.setOnClickListener {
                lifecycleScope.launch {
                    val apkUrl = "${MossSDK.BASE_URL}/download"
                    val packageName = requireActivity().packageName
                    if (GmsUtils.isPlayDistributionAvailable()) {
                        // Google Play is available on this device: open the store listing; devices without GMS fall back to the download page
                        try {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                data = Uri.parse("market://details?id=$packageName")
                                setPackage("com.android.vending")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            requireActivity().startActivity(intent)
                        } catch (e: Exception) {
                            ChromeUtils.startChromeTab(requireActivity(), apkUrl)
                        }
                    } else {
                        ChromeUtils.startChromeTab(requireActivity(), apkUrl)
                    }
                    if (!isIgnoreForceUpdate && update.forcedUpdate == true) {
                        UserManager.logout(false) {}// Fetch history data
                        // No need to clear the database: an over-the-top upgrade to the new version goes through MainActivity's home page check
                    } else {
                        dismiss()
                    }
                }
            }
        } ?: kotlin.run {
            dismiss()
        }
    }
}