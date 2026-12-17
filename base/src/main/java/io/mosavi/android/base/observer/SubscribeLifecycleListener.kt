package io.mosavi.android.base.observer

import kotlinx.coroutines.CoroutineScope

/**
 * Subscription lifecycle listener, letting the platform side (e.g. :inner-sdk) hook extra behavior when subscriptions are set up / cleaned up,
 * without :base exposing specific business semantics. The default no-op implementation is the open-source behavior.
 */
interface SubscribeLifecycleListener {

    /** Subscription link established (socket onOpen); [scope] is the subscription lifecycle scope. */
    fun onSubscribeOpen(scope: CoroutineScope) {}

    /** Subscription cleanup (logout / account switch). */
    fun onSubscribeClear() {}

    /**
     * Group metadata and members have been persisted: once each on login, cold start and returning to the foreground
     * (see [io.mosavi.android.base.manager.GroupOperateManager.onAppBecameActive]).
     *
     * Hook reads that depend on local group data here, not in onSubscribeOpen -- that's the socket connection,
     * which runs before group data is fetched.
     *
     * @param success false means the sync chain failed and local group data may still be stale. Dependents should "carry on
     *   with stale data if needed": a group data sync failure shouldn't block the features that depend on it.
     */
    fun onGroupDataSynced(success: Boolean) {}
}
