package io.mosavi.android.base.manager

import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.observer.MossNostrObservable
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.kv.UserSecretStore
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.util.concurrent.ConcurrentLinkedDeque

/**
 *  UserManager
 *  Saves user info, including the user list (unencrypted) and the current user's personal info (encrypted)
 */
object UserManager {

    private const val USERS = "user_profiles"

    private val lock = Any()

    @Volatile
    private var currentUser: User? = null

    private var listeners = ConcurrentLinkedDeque<OnUserStateListener>()

    fun addOnUserStateListener(listener: OnUserStateListener) {
        listeners.add(listener)
    }

    fun removeOnUserStateListener(listener: OnUserStateListener) {
        listeners.remove(listener)
    }

    fun loadUsers(): MutableList<User> = synchronized(lock) {
        loadUsersInternal()
    }

    private fun loadUsersInternal(): MutableList<User> {
        return try {
            readStoredUsers().map { user ->
                user.secretKey = resolveUserSecret(user)
                if (user.secretKey.isBlank()) {
                    user.isLoginSuccess = false
                }
                user
            }.toMutableList()
        } catch (e: Exception) {
            L.reportLog(e.stackTraceToString())
            mutableListOf()
        }
    }

    /** Reads the user list as stored in the normal KV, without resolving secrets from [UserSecretStore]. */
    private fun readStoredUsers(): MutableList<User> {
        val data = MossKV.getNormalKV().getBytes(USERS, null) ?: return mutableListOf()
        ByteArrayInputStream(data).use { bais ->
            ObjectInputStream(bais).use { ois ->
                return ois.readObject() as MutableList<User>
            }
        }
    }

    fun getUser(pubkey: String): User? {
        return loadUsers().find { it.pubkey == pubkey }
    }

    fun setRelayNotInUse(relay: Relay) {
        val user = getCurrentUserProfile() ?: return
//        user.usedRelay.remove(relay)
        if (!user.notUsedRelay.contains(relay)) {
            user.notUsedRelay.add(relay)
        }
        saveCurrentUser(user)
    }

    fun setRelayInUse(relay: Relay) {
        val user = getCurrentUserProfile() ?: return
        user.notUsedRelay.remove(relay)
//        if (!user.usedRelay.contains(relay)) {
//            user.usedRelay.add(relay)
//        }
        saveCurrentUser(user)
    }

    fun deleteRelay(relay: Relay): Boolean {
        getCurrentUserProfile()?.let {
            it.notUsedRelay.remove(relay)
//            it.usedRelay.remove(relay)
            saveCurrentUser(it)
            return true
        } ?: run { return false }
    }

    fun saveCurrentUser(account: User) {
        saveUser(account, true)
    }

    fun isMe(pubkey: String?): Boolean {
        return currentUser?.pubkey == pubkey
    }

    fun saveUser(account: User) {
        saveUser(account, false)
    }

    private var firstLoadedUser: User? = null

    private fun saveUser(account: User, isCurrent: Boolean) {
        val notifyLogin: Boolean
        synchronized(lock) {
            val users = loadUsersInternal()
            users.forEach { i ->
                if (i.pubkey == account.pubkey && account.secretKey.isBlank()) {
                    account.secretKey = i.secretKey
                }
            }
            val loginTime = System.currentTimeMillis()
            // 1. Update the basic state of the passed-in object
            account.isCurrent = isCurrent
            account.loginTime = loginTime
            // 2. Update the user list
            val existingUserIndex = users.indexOfFirst { it.pubkey == account.pubkey }

            if (existingUserIndex != -1) { // The user list already contains this user
                // Update the existing user
                val existingUser = users[existingUserIndex]
                // Only replace the object when data changed, but the state must stay in sync
                if (account.createdAt >= existingUser.createdAt) {
                    users[existingUserIndex] = account
                } else {
                    // Even if the object isn't replaced, make sure the state is correct
                    existingUser.isCurrent = isCurrent
                    existingUser.loginTime = account.loginTime
                }
            } else {
                // Add a new user
                users.add(account)
            }
            // 3. Mutual exclusion: if this one is set to true, all other users must be set to false
            if (isCurrent) {
                users.forEach {
                    if (it.pubkey != account.pubkey) it.isCurrent = false
                }
                currentUser = account
            }
            L.d("name ${account.name} createdAt ${account.createdAt} isCurrent:$isCurrent")
            saveUsersInternal(users)
            notifyLogin = isCurrent && firstLoadedUser != currentUser
            if (notifyLogin) {
                firstLoadedUser = currentUser
            }
        }
        // Listener callbacks run outside the lock to avoid deadlock
        if (notifyLogin) {
            L.d("onLogin")
            listeners.forEach { it.onLogin(account) }
        }
    }

    fun getCurrentUserProfile(): User? {
        if (currentUser?.isCurrent == true && currentUser?.secretKey?.isNotBlank() == true) {
            return currentUser
        } else {
            val cu = loadUsers().find { it.isCurrent && it.secretKey.isNotBlank() }
            currentUser = cu
            return currentUser
        }
    }

    /**
     * Waits for the server to remove this device's push token before a user-initiated logout or account switch, matching iOS.
     * Returns false when unregistration fails: the caller keeps the account logged in and shows an error.
     * Forced logout only calls [logout], which unregisters asynchronously.
     */
    suspend fun unregisterPushBeforeLogout(): Boolean {
        if (getCurrentUserProfile() == null) {
            return true
        }
        var isSuccess = true
        FirebaseManager.unregisterToken().catch { e ->
            L.e(e)
            isSuccess = false
        }.collect()
        return isSuccess
    }

    fun logout(isLoginSuccess: Boolean? = null, onSuccess: (() -> Unit)) {
        try {
            BurnCountdownManager.stopAndClear()
            if (getCurrentUserProfile() != null) {
                firstLoadedUser = null
                MossNostrObservable.clear()
                RelaySubscribeManager.clear()
                NostrClient.close()
                currentUser?.let { u ->
                    FirebaseManager.deleteToken()
                    listeners.forEach { l ->
                        l.onLogout(u)
                    }
                    isLoginSuccess?.let {
                        u.isLoginSuccess = isLoginSuccess
                    }
                    saveUser(u, false)
                    currentUser = null
                    UncheckApplyCountManager.clearCurrent()
                }
                MossSDK.platformDelegate.reset()
                DB.releaseDB(onSuccess)
            } else {
                onSuccess.invoke()
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    fun loginFailed(user: User) {
        val pubkey = KeyUtils.derivePubkey(user.secretKey)
        MossSDK.setKeys(pubkey, user.secretKey)
        NostrClient.close()
        user.isLoginSuccess = true
        saveCurrentUser(user)
        UncheckApplyCountManager.init()
        RelaySubscribeManager.addSelf(user)
        RelaySubscribeManager.subscribeInQueue(user)
        BurnCountdownManager.start()
    }

    fun deleteUser(deleteUser: User?) {
        deleteUser?.let { account ->
            firstLoadedUser = null
            val users = loadUsers()
            if (users.isNotEmpty()) {
                var delete: User? = null
                for (user in users) {
                    if (user.pubkey == account.pubkey) {
                        delete = user
                    }
                }
                delete?.let {
                    users.remove(it)
                }
            }
            UserSecretStore.delete(MossSDK.getContext(), account.pubkey)
            L.d("deleteUser ${account.name} createdAt ${account.createdAt}")
            saveUsers(users)
        }
    }

    fun saveUsers(users: MutableList<User>) = synchronized(lock) {
        saveUsersInternal(users)
    }

    private fun saveUsersInternal(users: MutableList<User>) {
        val savedSecrets = mutableMapOf<String, String>()
        try {
            users.forEach {
                savedSecrets[it.pubkey] = it.secretKey
                // Private keys live only in UserSecretStore (save logs its own failure); never written to the normal KV, matching iOS
                UserSecretStore.save(MossSDK.getContext(), it.pubkey, it.secretKey)
                it.secretKey = ""
            }
            ByteArrayOutputStream().use { baos ->
                ObjectOutputStream(baos).use { oos ->
                    oos.writeObject(users)
                    oos.flush()
                    MossKV.getNormalKV().putBytes(USERS, baos.toByteArray())
                    MossKV.getNormalKV().sync()
                }
            }
        } catch (e: Exception) {
            L.e(e)
        } finally {
            users.forEach {
                savedSecrets[it.pubkey]?.let { secret -> it.secretKey = secret }
            }
        }
    }

    private fun resolveUserSecret(user: User): String {
        return UserSecretStore.get(MossSDK.getContext(), user.pubkey).orEmpty()
    }

}

interface OnUserStateListener {
    /**
     * Called on app start, login and account switching
     */
    fun onLogin(user: User)
    fun onLogout(user: User)
}