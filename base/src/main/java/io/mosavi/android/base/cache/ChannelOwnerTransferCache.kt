package io.mosavi.android.base.cache

import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferStatus
import java.util.concurrent.ConcurrentHashMap

object ChannelOwnerTransferCache {

    private val channelTransferApplies = ConcurrentHashMap<String, ChannelOwnerTransferRes>()

    /** Terminal state: the transfer flow has ended; applyId is cleared in the cache to mean "no pending request" */
    private val terminalStates = setOf(
        ChannelOwnerTransferStatus.CANCELED,
        ChannelOwnerTransferStatus.REJECTED,
        ChannelOwnerTransferStatus.EXPIRED,
    )

    fun clear() {
        channelTransferApplies.clear()
    }

    /**
     * Handles the request
     */
    fun changeApplied(applyId: String): List<ChannelOwnerTransferRes> {
        channelTransferApplies.forEach { (_, v) ->
            if (v.applyId == applyId) {
                channelTransferApplies[v.channelId] = v.copy(applyId = "")
            }
        }
        return channelTransferApplies.values.toList()
    }

    fun addCache(res: List<ChannelOwnerTransferRes>): List<ChannelOwnerTransferRes> {
        res.forEach { i ->
            channelTransferApplies[i.channelId] =
                if (i.status in terminalStates) i.copy(applyId = "") else i
        }
        return channelTransferApplies.values.toList()
    }

    fun removeCache(channelId: String): List<ChannelOwnerTransferRes> {
        channelTransferApplies.remove(channelId)
        return channelTransferApplies.values.toList()
    }

    fun getChannelApply(channelId: String?): ChannelOwnerTransferRes? =
        channelId?.let { channelTransferApplies[it] }

    fun getAllApplies(): List<ChannelOwnerTransferRes> = channelTransferApplies.values.toList()
}
