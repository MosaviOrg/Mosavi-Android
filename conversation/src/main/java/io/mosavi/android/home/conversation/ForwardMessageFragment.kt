package io.mosavi.android.home.conversation

import android.animation.ValueAnimator
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseVMBottomSheetFragment
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.R
import io.mosavi.android.home.adapter.ForwardMessageAdapter
import io.mosavi.android.home.conversation.vm.ForwardMessageVM
import io.mosavi.android.home.databinding.FragmentForwardMessageBinding
import io.mosavi.android.home.model.ForwardRealMessage
import io.mosavi.android.media_preview.util.ShareFilesUploadHelper
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.vo.SelectConversationRoom
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.service_interface.contact.ContactShareFilesService
import io.mosavi.android.service_interface.contact.ShareFileUploadStateListener
import io.mosavi.android.toolkit.keyboard.hideSoftInput
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch


class ForwardMessageFragment :
    BaseVMBottomSheetFragment<ForwardMessageVM, FragmentForwardMessageBinding>() {

    @AttrValueAutowiredAnno
    var shareText: String? = null

    @AttrValueAutowiredAnno
    var action: String? = null

    @AttrValueAutowiredAnno
    var shareUris: ArrayList<Uri>? = null

    @AttrValueAutowiredAnno
    var rooms: ArrayList<SelectConversationRoom>? = null

    val shareFilesService = ContactShareFilesService::class.service()

    private var networkChangeListener =
        object : NetworkUtils.OnNetworkStatusChangedListener {
            override fun onDisconnected() {}

            override fun onConnected() {
                lifecycleScope.launch(Dispatchers.IO) {
                    val unUploadedUris = ArrayList<Uri>()
                    shareUris?.forEach { uri ->
                        val file = shareFilesService?.getShareUris()?.get(uri)
                        if (file == null) {
                            unUploadedUris.add(uri)
                        }
                    }
                    if (unUploadedUris.isNotEmpty())
                        ShareFilesUploadHelper.uploadShareFiles(shareUris) //Upload files not yet uploaded
                }
            }
        }

    companion object {
        fun newInstance(
            shareText: String?,
            shareUris: ArrayList<Uri>?,
            rooms: ArrayList<SelectConversationRoom>,
            action: String?,
        ): ForwardMessageFragment {
            return ForwardMessageFragment().apply {
                arguments = Bundle().apply {
                    putParcelableArrayList("rooms", rooms)
                    putString("action", action)
                    putString("shareText", shareText)
                    putParcelableArrayList("shareUris", shareUris)
                }
            }
        }
    }

    override fun obtainViewModel(): ForwardMessageVM {
        return createFragmentViewModel<ForwardMessageVM>().value
    }

    override fun obtainViewBinding(): FragmentForwardMessageBinding {
        return FragmentForwardMessageBinding.inflate(layoutInflater)
    }

    private var shareHeight = 0
    override fun loadData() {
        val adapter = ForwardMessageAdapter(binding.shareSendRecycler)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            val roomList = it.data.filterNot { item -> item is ForwardRealMessage }
                            val fileList = it.data.filterIsInstance<ForwardRealMessage>()
                            // Get the screen height
                            val displayMetrics = DisplayMetrics()
                            requireActivity().windowManager.defaultDisplay.getMetrics(
                                displayMetrics
                            )
                            val screenHeight = displayMetrics.heightPixels
                            // Compute the max height
                            val maxHeight = screenHeight - 100.dp2px()
                            binding.llBottomShare.post {
                                val sheetHeight = binding.llBottomShare.height
                                //Compute the RecyclerView height in advance
                                val roomHeight = (roomList.size + 1).div(2) * 54.dp2px()
                                val fileHeight = if (fileList.isNotEmpty()) {
                                    val file = fileList.first()
                                    when (file.type) {
                                        MessageType.IMAGE.value, MessageType.VIDEO.value -> {
                                            188.dp2px()
                                        }

                                        MessageType.FILE.value -> {
                                            104.dp2px()
                                        }

                                        MessageType.CONTACT_CARD.value -> {
                                            88.dp2px()
                                        }

                                        MessageType.GROUP_CARD.value -> {
                                            100.dp2px()
                                        }

                                        else -> {
                                            60.dp2px()
                                        }
                                    }
                                } else {
                                    0
                                }
                                val totalHeight = roomHeight + sheetHeight + fileHeight
                                shareHeight = totalHeight
                                if (totalHeight > maxHeight) {
                                    shareHeight = maxHeight
                                }
                                setBottomSheetHeight(shareHeight)
                                adapter.update(it.data)
                                dialog?.window?.run {
                                    val contentView = findViewById<View>(android.R.id.content)
                                    ViewCompat.setOnApplyWindowInsetsListener(contentView) { view, insets ->
                                        val imeVisible =
                                            insets.isVisible(WindowInsetsCompat.Type.ime())//Whether the soft keyboard is visible
                                        val imeHeight =
                                            insets.getInsets(WindowInsetsCompat.Type.ime()).bottom//Soft keyboard height
                                        val optionsHeight =
                                            binding.llShareOptions.height + 42.dp2px()
                                        val translationY =
                                            if (imeVisible) -(imeHeight - optionsHeight).toFloat() else 0f
                                        if (imeVisible) {
                                            if ((shareHeight - optionsHeight) + imeHeight > maxHeight) {
                                                setBottomSheetHeight(maxHeight - imeHeight)
                                            }
                                        } else {
                                            setBottomSheetHeight(shareHeight)
                                        }
                                        view.animate()
                                            .translationY(translationY)
                                            .setDuration(200)
                                            .start()
                                        WindowInsetsCompat.CONSUMED
                                    }
                                }
                            }
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.messageForwardState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            if (it.data) {
                                dismissLoadingDialog()
                                setFragmentResult(
                                    "shareRequestKey",
                                    Bundle().apply { putBoolean("isSend", true) })
                                dismissAllowingStateLoss()
                            } else {
                                //On tapping send with files still uploading, add a listener
                                shareFilesService?.addShareFileUploadStateListener(object :
                                    ShareFileUploadStateListener {
                                    override fun onCompleted() { //Automatically resend the message once all shared files finish uploading
                                        sendMessages()
                                    }
                                })
                            }
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }

        viewModel.load(shareText, shareUris, rooms, action)
        binding.shareSendCancel.setOnClickListener {
            dismissAllowingStateLoss()
        }
        binding.shareSendConfirm.setOnClickListener {
            if (NetworkUtils.checkNetworkConnected()) {
                sendMessages()
            } else {
                Toaster.showLong(io.mosavi.android.base.R.string.toast_network_error)
                //Set a listener if there is currently no network
                NetworkUtils.registerNetworkStatusChangedListener(
                    networkChangeListener
                )
            }
        }
        binding.shareSendInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                val imm =
                    context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                view?.let { v ->
                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                }
                hideSoftInput()
                return@setOnEditorActionListener true // Consume the event to stop further propagation
            }
            false
        }
    }

    private fun setBottomSheetHeight(height: Int) {
        val startHeight = binding.llBottomShare.height
        animateHeightChange(binding.llBottomShare, startHeight, height)
    }

    private fun animateHeightChange(
        view: View,
        startHeight: Int,
        endHeight: Int
    ) {
        val animator = ValueAnimator.ofInt(startHeight, endHeight)
        animator.addUpdateListener { valueAnimator ->
            val value = valueAnimator.animatedValue as Int
            val layoutParams = view.layoutParams
            layoutParams.height = value
            view.layoutParams = layoutParams
        }
        animator.duration = 200
        animator.start()
    }

    private fun sendMessages() {
        viewModel.sendForwardMessage(
            shareText,
            shareUris,
            rooms,
            action,
            binding.shareSendInput.text.toString(),
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.window?.run {
            val contentView = findViewById<View>(android.R.id.content)
            ViewCompat.setOnApplyWindowInsetsListener(contentView) { _, _ ->
                WindowInsetsCompat.CONSUMED
            }
        }
        dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.let { bottomSheet ->
                val behavior =
                    BottomSheetBehavior.from(bottomSheet)
                behavior.state =
                    BottomSheetBehavior.STATE_EXPANDED // Expand directly to the max height
            }
        binding.shareSendTitle.text = "${getString(R.string.se_confirm_sheet_title)}:"
    }

    override fun onDestroy() {
        dismissLoadingDialog()
        NetworkUtils.unregisterNetworkStatusChangedListener(
            networkChangeListener
        )
        shareFilesService?.removeShareFileUploadStateListener()
        super.onDestroy()
    }
}
