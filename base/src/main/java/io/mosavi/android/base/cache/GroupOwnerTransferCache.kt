package io.mosavi.android.base.cache

import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferStatus
import java.util.concurrent.ConcurrentHashMap

object GroupOwnerTransferCache {

    private var groupTransferApplies = ConcurrentHashMap<String, GroupOwnerTransferRes>()

    fun clear() {
        groupTransferApplies.clear()
    }

    /**
     * Handles the request
     */
    fun changeApplied(applyId: String): List<GroupOwnerTransferRes> {
        groupTransferApplies.forEach { (k, v) ->
            if (v.applyId == applyId) {
                v.applyId = ""
            }
        }
        val items = mutableListOf<GroupOwnerTransferRes>()
        groupTransferApplies.forEach {
            items.add(it.value)
        }
        return items
    }

    fun addCache(res: List<GroupOwnerTransferRes>): List<GroupOwnerTransferRes> {
        val items = mutableListOf<GroupOwnerTransferRes>()
        val groupTransferApplies = groupTransferApplies
        res.forEach { i ->
            if (i.status == GroupOwnerTransferStatus.CANCELED.status || i.status == GroupOwnerTransferStatus.REJECTED.status || i.status == GroupOwnerTransferStatus.EXPIRED.status) {
                i.applyId = ""
            }
            groupTransferApplies[i.groupId] = i
        }
        groupTransferApplies.forEach {
            items.add(it.value)
        }
        return items
    }

    fun getGroupApply(groupId: String?): GroupOwnerTransferRes? {
        groupTransferApplies.forEach { (k, v) ->
            if (k == groupId) {
                return v
            }
        }
        return null
    }

    fun removeCache(groupId: String?) {
        groupTransferApplies.remove(groupId)
    }

}