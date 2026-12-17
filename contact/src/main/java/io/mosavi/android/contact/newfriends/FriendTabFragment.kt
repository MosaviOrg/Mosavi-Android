package io.mosavi.android.contact.newfriends

import android.os.Bundle
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.brv.BindingAdapter
import io.mosavi.android.base.fragment.BaseVMFragment
import io.mosavi.android.base.manager.UncheckApplyCountManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.contact.adapter.ContactApplyAdapter
import io.mosavi.android.contact.databinding.FragmentNewFriendsBinding
import io.mosavi.android.contact.newfriends.vm.FriendTabVM
import io.mosavi.android.sdk.model.UiState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class FriendTabFragment : BaseVMFragment<FriendTabVM, FragmentNewFriendsBinding>() {

    @AttrValueAutowiredAnno
    var isMoss: Boolean? = null

    companion object {
        fun newInstance(isMoss: Boolean): FriendTabFragment {
            return FriendTabFragment().apply {
                arguments = Bundle().apply { putBoolean("isMoss", isMoss) }
            }
        }
    }

    override fun obtainViewModel(): FriendTabVM {
        return createFragmentViewModel<FriendTabVM>().value
    }

    override fun loadData() {
        UncheckApplyCountManager.clear()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.newFriendsRecyclerView.setPadding(0, 0, 0, systemBars.bottom)
            insets
        }
        var adapter: BindingAdapter? = null
        activity?.let { act ->
            UserManager.getCurrentUserProfile()?.let { u ->
                adapter = ContactApplyAdapter(act, binding.newFriendsRecyclerView).adapter
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            adapter?.models = it.data
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        if (isMoss == true) {
            viewModel.loadMossNewFriends(this)
        } else {
            viewModel.loadNostrNewFriends()
        }
    }

    override fun obtainViewBinding(): FragmentNewFriendsBinding {
        return FragmentNewFriendsBinding.inflate(layoutInflater)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        UncheckApplyCountManager.clear()
    }
}