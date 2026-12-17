package io.mosavi.android.my.profile.vm

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.observer.UserObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.my.R
import io.mosavi.android.my.net.MyRepository
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.util.fromJson
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch

class MyProfileVM : BaseVM<User>() {

    private var eventId: String? = null

    fun loadUser(life: LifecycleOwner) {
        val u = UserManager.getCurrentUserProfile()
        u?.let {
            viewModelScope.launch {
                _uiSharedState.emit(UiState.Success(u))
            }
        }
        val listener = object : NostrObservableResultListener {
            override fun onOk(eventId: String) {

            }

            override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                if (eventId == null) {
                    Toaster.show(R.string.toast_network_error)
                }
            }

            override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                if (u?.pubkey == event.pubkey) {
                    event.content.fromJson<AccountMetadata>()?.let { a ->
                        val cur = applyIfChanged(a)
                        if (eventId == event.id) {
                            eventId = null
                            // Whichever arrives first between this and updateUser's PUT success path emits: the later one sees "no change"
                            // and stays silent, avoiding a double emit that rebinds the avatar twice and cancels Coil's in-flight request
                            cur?.let {
                                viewModelScope.launch {
                                    _uiSharedState.emit(UiState.Success(it))
                                }
                            }
                        }
                    }
                }
            }

            override fun onEOSE(relay: Relay, subscribeId: SubId) {

            }
        }
        UserObservable.addMetaDataObservable(life, listener)
    }

    fun updateUser(account: AccountMetadata?) {
        viewModelScope.launch {
            val u = UserManager.getCurrentUserProfile()
            if (u == null || account == null) {
                return@launch
            }
            val keys = Keys(u.pubkey, u.secretKey)

            val event = Event.createMetadataEvent(
                metadata = account,
                keys = keys,
            )
            eventId = event.id
            MyRepository.updateMyProfile(event).catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect {
                event.content.fromJson<AccountMetadata>()?.let { a ->
                    Toaster.show(R.string.universal_succeed)
                    // Whichever arrives first between this and the relay echo emits: the later one sees "no change" and stays silent, avoiding a double emit
                    // that rebinds the avatar within milliseconds and cancels Coil's in-flight request (the first avatar change gets stuck on the placeholder)
                    applyIfChanged(a)?.let { cur ->
                        _uiSharedState.emit(UiState.Success(cur))
                    }
                }
            }
        }
    }

    /**
     * Re-reads the current profile and compares it with a field by field; writes and returns the updated User only if something changed, otherwise returns null.
     * The comparison must use the freshly re-read profile: the PUT success and echo paths each hold stale references that are out of sync, and comparing with those would make both report "changed".
     */
    private fun applyIfChanged(a: AccountMetadata): User? {
        val cur = UserManager.getCurrentUserProfile() ?: return null
        val changed = cur.name != a.name || cur.displayName != a.displayName ||
                cur.about != a.about || cur.picture != a.picture ||
                cur.location != a.location || cur.gender != a.gender
        if (!changed) return null
        cur.name = a.name
        cur.displayName = a.displayName
        cur.about = a.about
        cur.picture = a.picture
        cur.location = a.location
        cur.gender = a.gender
        UserManager.saveCurrentUser(cur)
        return cur
    }
}