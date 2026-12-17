package io.mosavi.android.home.conversation.profile

import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.home.databinding.FragmentBurnCustomTtlBinding
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.cache.BurnCache
import io.mosavi.android.sdk.model.res.BurnConfig
import io.mosavi.android.sdk.model.res.BurnCustomTime
import io.mosavi.android.sdk.util.TimeUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.zyyoona7.wheel.WheelView
import com.zyyoona7.wheel.adapter.ArrayWheelAdapter
import com.zyyoona7.wheel.listener.OnItemSelectedListener
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BurnCustomTTLFragment : BaseBottomSheetFragment<FragmentBurnCustomTtlBinding>() {

    @AttrValueAutowiredAnno
    var ttl: Long? = null

    companion object {
        const val TAG = "BurnCustomTTLFragment"
        const val REQUEST_KEY = "custom_ttl_request"
        const val ARGS_TTL = "ttl"
        fun newInstance(ttl: Long) = BurnCustomTTLFragment().apply {
            arguments = Bundle().apply {
                putLong(ARGS_TTL, ttl)
            }
        }
    }

    override fun obtainViewBinding(): FragmentBurnCustomTtlBinding {
        return FragmentBurnCustomTtlBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val burnConfig = BurnCache.burnConfig
        val times = mutableListOf<Long>()
        for (i in 0..100L) {
            times.add(i)
        }
        val pair = TimeUtils.parseTTL(ttl)
        val time = pair.first
        val unit = pair.second
        binding.burnCustomTime.setData(times)
        var unitPosition = 0
        var needSetTime = false
        burnConfig.customTimes.forEachIndexed { i, item ->
            if (item.unit == unit) {
                unitPosition = i
                needSetTime = true
                return@forEachIndexed
            }
        }
        setTimeRange(burnConfig, unitPosition)
        binding.burnCustomUnit.setTextFormatter { item ->
            if (item is BurnCustomTime) {
                "${getString(item.title)}"
            } else {
                ""
            }
        }
        binding.burnCustomUnit.setOnItemSelectedListener(object : OnItemSelectedListener {
            override fun onItemSelected(
                wheelView: WheelView, adapter: ArrayWheelAdapter<*>, position: Int
            ) {
                setTimeRange(burnConfig, position)
            }
        })
        binding.burnCustomUnit.setData(burnConfig.customTimes)
        binding.burnCustomUnit.setSelectedPosition(unitPosition)
        var timePosition = times.indexOf(time)
        if (timePosition < 0) {
            timePosition = 0
        }
        lifecycleScope.launch {
            if (needSetTime) {
                delay(100)
                binding.burnCustomTime.setSelectedPosition(timePosition, isSmoothScroll = true)
            }
        }
        binding.burnCustomCancel.setOnClickListener {
            dismiss()
        }
        binding.burnCustomSave.setOnClickListener {
            val time = binding.burnCustomTime.getSelectedItem<Long>()
            val unit = binding.burnCustomUnit.getSelectedPosition()
            setFragmentResult(REQUEST_KEY, Bundle().apply {
                putLong(
                    ARGS_TTL,
                    ConversationUtils.getSecond(time, burnConfig.customTimes[unit].unit)
                )
            })
            dismiss()
        }
    }

    private fun setTimeRange(
        burnConfig: BurnConfig, newPosition: Int
    ) {
        try {
            val time = burnConfig.customTimes[newPosition]
            val start = time.range[0]
            val end = time.range[1]
            binding.burnCustomTime.setSelectableRange(
                start.toInt(), end.toInt(), overRangeMode = WheelView.OverRangeMode.HIDE_ITEM
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}