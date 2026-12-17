package io.mosavi.android.login

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.openNotificationSetting
import io.mosavi.android.login.databinding.FragmentNotificationSettingDialogBinding

class NotificationSettingDialogFragment :
    BaseDialogFragment<FragmentNotificationSettingDialogBinding>() {

    private var isPositive: Boolean = false
    companion object {
        const val TAG = "NotificationSettingDialogFragment"
        const val RESULT_KEY = "notification_setting_result_key"
        fun newInstance(): NotificationSettingDialogFragment {
            return NotificationSettingDialogFragment()
        }
    }

    override fun obtainViewBinding(): FragmentNotificationSettingDialogBinding {
        return FragmentNotificationSettingDialogBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.setCanceledOnTouchOutside(false)
        binding.notificationSettingCancel.setOnClickListener { dismiss() }
        binding.notificationSettingConfirm.setOnClickListener {
            isPositive=true
            activity?.openNotificationSetting()
            dismiss()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        setFragmentResult(TAG, Bundle().apply {
            putBoolean(RESULT_KEY, isPositive)
        })
    }
}