package io.mosavi.android.moments.ui.moments

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.fragment.BaseLazyVMFragment
import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.moments.R
import io.mosavi.android.moments.adapter.DiscoverAdapter
import io.mosavi.android.moments.databinding.FragmentDiscoverBinding
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class DiscoverFragment : BaseLazyVMFragment<DiscoverVM, FragmentDiscoverBinding>() {

    @AttrValueAutowiredAnno
    var insets: IntArray? = null

    companion object Companion {
        fun newInstance(insets: IntArray): DiscoverFragment {
            return DiscoverFragment().apply {
                arguments = Bundle().apply {
                    putIntArray("insets", insets)
                }
            }
        }
    }

    override fun obtainViewModel(): DiscoverVM {
        return createFragmentViewModel<DiscoverVM>().value
    }

    override fun obtainViewBinding(): FragmentDiscoverBinding {
        val momentsBinding = FragmentDiscoverBinding.inflate(layoutInflater)
        insets = arguments?.getIntArray("insets")
        insets?.let {
            momentsBinding.root.setPadding(0, it[1], 0, 0)
        }
        return momentsBinding
    }

    override fun loadData() {
        initToolbar()
        val discoverAdapter = DiscoverAdapter(binding.rvDiscoveryAd, this@DiscoverFragment)
        discoverAdapter.setData(
            listOf(
                MomentsUnread(0, null, null)
            )
        )
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(MomentsUnread::class).collect { event ->
                discoverAdapter.updateMoments(event)
            }
        }
    }


    private fun initToolbar() {
        binding.momentsToolbar.setTitleColor(io.mosavi.android.resource.R.color.text_color_secondary)
        binding.momentsToolbar.initToolbar(true, getString(R.string.discover_tab_name))
        binding.momentsToolbar.hideDivider()
    }
}