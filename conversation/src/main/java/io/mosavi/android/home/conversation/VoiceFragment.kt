package io.mosavi.android.home.conversation

import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.fragment.BaseVMFragment
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.getScreenHeight
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.vm.VoiceVM
import io.mosavi.android.home.databinding.FragmentVoiceNewBinding
import io.mosavi.android.resource.LottieAssetNames
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class VoiceFragment : BaseVMFragment<VoiceVM, FragmentVoiceNewBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var motionEvent: MotionEvent? = null

    @AttrValueAutowiredAnno
    var height: Int = 0

    private var timer: Timer? = null
    private var isLasted = false
    private var stopSuccess = false
    private var screenHeight: Int? = 0

    companion object {

        const val REQUEST_KEY = "VoiceFragment"
        const val ARGS_AUDIO_URL = "args_audio_url"
        const val ARGS_AUDIO_DURATION = "args_audio_duration"

        fun newInstance(pubkey: String?, height: Int, event: MotionEvent) = VoiceFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", pubkey)
                putInt("height", height)
                putParcelable("motionEvent", event)
            }
        }
    }

    override fun obtainViewModel(): VoiceVM {
        return createFragmentViewModel<VoiceVM>().value
    }

    override fun loadData() {
        pubkey?.let {
            viewModel.record(it)
        }
    }

    override fun obtainViewBinding(): FragmentVoiceNewBinding {
        return FragmentVoiceNewBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        screenHeight = getScreenHeight()
        timer = Timer()
        timer?.startTimer(60_000, 1000, onProgress = {
            L.d("onProgress $it")
            if (it <= 10_000) {
                lifecycleScope.launch(Dispatchers.Main) {
                    if (isAdded && !isDetached && activity?.isDestroyed == false) {
                        isLasted = true
                        binding.voiceInputWave.gone()
                        changeVoiceView()
                        binding.voiceInputCountdown.text =
                            getStr(
                                R.string.audio_message_panel_countdown_android,
                                (it / 1000).toString()
                            )
                    }
                }
                if (it == 1000L) {
                    lifecycleScope.launch(Dispatchers.Main) {
                        if (isAdded && !isDetached && activity?.isDestroyed == false) {
                            stopSuccess = viewModel.stopRecord()
                            finish()
                        }
                    }
                }
            }
        }, onFinish = {
            lifecycleScope.launch(Dispatchers.Main) {
                if (isAdded && !isDetached && activity?.isDestroyed == false) {
                    stopSuccess = viewModel.stopRecord()
                }
            }
        })
        voiceMotionEvent()
    }

    fun setTouchEvent(event: MotionEvent) {
        motionEvent = event
        if (timer != null) {
            voiceMotionEvent()
        }
    }

    private fun voiceMotionEvent() {
        if (motionEvent?.action == MotionEvent.ACTION_UP) {
            stopSuccess = viewModel.stopRecord()
            finish()
        } else if (motionEvent?.action == MotionEvent.ACTION_MOVE || motionEvent?.action == MotionEvent.ACTION_DOWN) {
            changeVoiceView()
        }
    }

    private fun changeVoiceView() {
        val isCancel = inCancelView()
        if (isCancel) {
            binding.voiceInputHint.setText(R.string.audio_message_panel_release_cancel)
            binding.voiceInputWave.visible(!isLasted)
            binding.voiceInputWave.setImageResource(io.mosavi.android.resource.R.drawable.ic_voice_back)
        } else {
            binding.voiceInputHint.setText(R.string.audio_message_panel_release_send)
            binding.voiceInputWave.visible(!isLasted)
            binding.voiceInputCountdown.visible(isLasted)
            if (!isLasted) {
                if (!binding.voiceInputWave.isAnimating) {
                    binding.voiceInputWave.setAnimation(LottieAssetNames.IC_VOICE_WAVE)
                    binding.voiceInputWave.playAnimation()
                }
            }
        }
    }

    private fun finish() {
        timer?.stopTimer()
        timer = null
        try {
            if (inCancelView()) {
                parentFragmentManager.setFragmentResult(REQUEST_KEY, Bundle().apply {
                    putString(ARGS_AUDIO_URL, "")
                })
            } else {
                if (stopSuccess) {
                    viewModel.getFilePath()?.let {
                        val duration = MediaUtil.getMediaDuration(it)
                        if (duration > 1000) {
                            parentFragmentManager.setFragmentResult(
                                REQUEST_KEY,
                                Bundle().apply {
                                    putString(ARGS_AUDIO_URL, it)
                                    putLong(ARGS_AUDIO_DURATION, duration)
                                })
                        } else {
                            Toaster.show(R.string.audio_message_too_short_info)
                        }
                    } ?: run {
                        Toaster.show(R.string.audio_message_too_short_info)
                    }

                } else {
                    Toaster.show(R.string.audio_message_too_short_info)
                }
            }
            parentFragmentManager.popBackStack()
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun inCancelView() =
        ((screenHeight ?: 0).toInt() - (motionEvent?.rawY ?: 0).toInt()) > height

    override fun onDestroyView() {
        super.onDestroyView()
        timer?.stopTimer()
        timer = null
    }
}

class Timer {
    private var job: Job? = null

    fun startTimer(
        millisInFuture: Long,
        countDownInterval: Long,
        onProgress: ((Long) -> Unit)? = null,
        onFinish: () -> Unit,
    ) {
        job = CoroutineScope(Dispatchers.Default).launch {
            val totalTicks = millisInFuture / countDownInterval
            for (i in totalTicks downTo 1) {
                ensureActive()
                delay(countDownInterval)
                onProgress?.invoke(i * countDownInterval)
            }
            if (isActive) {
                onFinish.invoke()
            }
        }
    }

    fun stopTimer() {
        job?.cancel()
    }
}