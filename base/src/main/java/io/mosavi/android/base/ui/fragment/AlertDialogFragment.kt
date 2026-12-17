package io.mosavi.android.base.ui.fragment

import android.content.DialogInterface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AlertDialogFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    private val titleResKey = "titleRes"
    private val contentResKey = "contentRes"
    private val contentStrKey = "contentStr"
    private val negativeResKey = "negativeRes"
    private val positiveResKey = "positiveRes"
    private val positiveColorResKey = "positiveColorRes"
    private val isCancelKey = "isCancel"
    private val innerRequestKey = "requestKey"
    private val contentGravityKey = "contentGravity"

    private var isPositive: Boolean = false

    companion object {
        const val TAG = "AlertDialogFragment"
        const val REQUEST_KEY = "alert_dialog_request_key"
        const val RESULT_IS_POSITIVE_KEY = "alert_dialog_is_positive_key"
        fun newInstance(
            titleRes: Int?,
            contentRes: Int?,
            negativeRes: Int?,
            positiveRes: Int?,
            positiveColorRes: Int? = null,
            isCancel: Boolean = true,
            requestKey: String? = REQUEST_KEY
        ): AlertDialogFragment {
            return AlertDialogFragment().apply {
                arguments = Bundle().apply {
                    putInt(titleResKey, titleRes ?: 0)
                    putInt(contentResKey, contentRes ?: 0)
                    putInt(negativeResKey, negativeRes ?: 0)
                    putInt(positiveResKey, positiveRes ?: 0)
                    putInt(positiveColorResKey, positiveColorRes ?: 0)
                    putBoolean(isCancelKey, isCancel)
                    putString(innerRequestKey, requestKey)
                }
            }
        }

        fun newInstance(
            titleRes: Int?,
            contentStr: String?,
            negativeRes: Int?,
            positiveRes: Int?,
            requestKey: String? = REQUEST_KEY,
            positiveColorRes: Int? = null,
            contentGravity: Int = Gravity.CENTER
        ): AlertDialogFragment {
            return AlertDialogFragment().apply {
                arguments = Bundle().apply {
                    putInt(titleResKey, titleRes ?: 0)
                    putString(contentStrKey, contentStr ?: "")
                    putInt(negativeResKey, negativeRes ?: 0)
                    putInt(positiveResKey, positiveRes ?: 0)
                    putString(innerRequestKey, requestKey)
                    putInt(contentGravityKey, contentGravity)
                    putInt(positiveColorResKey, positiveColorRes ?: 0)
                }
            }
        }

        suspend fun showAlertDialogSuspend(
            fa: FragmentActivity,
            titleRes: Int,
            contentRes: Int,
            positiveRes: Int,
            negativeRes: Int? = null,
            isCancel: Boolean = false
        ): Boolean = suspendCancellableCoroutine { cont ->
            val f = newInstance(
                titleRes = titleRes,
                contentRes = contentRes,
                negativeRes = negativeRes,
                positiveRes = positiveRes,
                isCancel = isCancel
            )
            val fm = fa.supportFragmentManager
            CoroutineScope(Dispatchers.Main).launch {
                fm.setFragmentResultListener(REQUEST_KEY, fa) { _, bundle ->
                    if (cont.isActive) {
                        cont.resume(bundle.getBoolean(RESULT_IS_POSITIVE_KEY))
                    }
                }
            }
            f.show(fm, TAG)
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val contentGravity = arguments?.getInt(contentGravityKey, Gravity.CENTER) ?: Gravity.CENTER
        isCancelable = arguments?.getBoolean(isCancelKey) ?: true
        dialog?.setCancelable(isCancelable)
        dialog?.setCanceledOnTouchOutside(isCancelable)
        val title = arguments?.getInt(titleResKey) ?: 0
        if (title != 0) {
            binding.dialogAlertTitle.text = getString(title)
            binding.dialogAlertTitle.visible()
        } else {
            binding.dialogAlertTitle.gone()
        }
        val content = arguments?.getInt(contentResKey) ?: 0
        if (content != 0) {
            binding.dialogAlertContent.text = getString(content)
            binding.dialogAlertContent.visible()
        } else {
            binding.dialogAlertContent.gone()
        }
        binding.dialogAlertContent.gravity = contentGravity
        val contentStr = arguments?.getString(contentStrKey) ?: ""
        if (contentStr.isNotEmpty()) {
            binding.dialogAlertContent.text = contentStr
            binding.dialogAlertContent.visible()
        }
        val negative = arguments?.getInt(negativeResKey) ?: 0
        if (negative != 0) {
            binding.dialogAlertCancel.text = getString(negative)
            binding.dialogAlertCancel.visible()
        } else {
            binding.dialogAlertCancel.gone()
        }
        val positive = arguments?.getInt(positiveResKey) ?: 0
        if (positive != 0) {
            binding.dialogAlertConfirm.text = getString(positive)
            binding.dialogAlertConfirm.visible()
        } else {
            binding.dialogAlertConfirm.gone()
        }
        if (negative != 0 && positive != 0) {
            binding.dialogBottomDivider.visible()
        } else {
            binding.dialogBottomDivider.gone()
        }
        val positiveColor = arguments?.getInt(positiveColorResKey) ?: 0
        if (positiveColor != 0) {
            binding.dialogAlertConfirm.setTextColor(
                ContextCompat.getColor(binding.dialogAlertConfirm.context, positiveColor)
            )
        }
        binding.dialogAlertCancel.setOnSingleClickListener {
            dismissAllowingStateLoss()
        }
        binding.dialogAlertConfirm.setOnSingleClickListener {
            isPositive = true
            dismissAllowingStateLoss()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        val key = arguments?.getString(innerRequestKey) ?: REQUEST_KEY
        super.onDismiss(dialog)
        setFragmentResult(key, Bundle().apply {
            putBoolean(RESULT_IS_POSITIVE_KEY, isPositive)
        })
    }

}