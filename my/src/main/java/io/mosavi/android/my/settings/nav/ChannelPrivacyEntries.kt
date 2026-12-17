package io.mosavi.android.my.settings.nav

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.mosavi.android.base.compose.nav.Navigator
import io.mosavi.android.base.manager.MyRoute
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.my.settings.screen.ChannelPrivacyScreen
import io.mosavi.android.my.settings.vm.ChannelPrivacyVM
import io.mosavi.android.sdk.model.UiState
import com.hjq.toast.Toaster

/**
 * Registers the Nav3 entries for the Channel Privacy settings flow.
 *
 * Caller: [io.mosavi.android.my.MyModuleNav.register].
 */
internal fun EntryProviderScope<NavKey>.installChannelPrivacyEntries(navigator: Navigator) {
    entry<MyRoute.ChannelPrivacy> {
        ChannelPrivacyEntry(navigator)
    }
}

@Composable
private fun ChannelPrivacyEntry(navigator: Navigator) {
    val activity = LocalActivity.current
    val vm: ChannelPrivacyVM = viewModel()

    var requireConsent by remember { mutableStateOf(false) }

    LaunchedEffect(vm) {
        vm.load()
    }

    LaunchedEffect(vm, activity) {
        vm.uiSharedState.collect { state ->
            when (state) {
                is UiState.Loading -> activity?.showLoadingDialog()
                is UiState.Success -> {
                    activity?.dismissLoadingDialog()
                    requireConsent = state.data
                }

                is UiState.Error -> {
                    activity?.dismissLoadingDialog()
                    Toaster.show(state.e.message)
                }

                UiState.Default -> Unit
            }
        }
    }

    ChannelPrivacyScreen(
        requireConsent = requireConsent,
        onRequireConsentChange = vm::setRequireConsent,
        onBackClick = {
            if (!navigator.back()) activity?.finish()
        },
    )
}
