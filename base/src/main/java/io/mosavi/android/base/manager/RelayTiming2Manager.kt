package io.mosavi.android.base.manager

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal abstract class RelayTiming2Manager(private val timeKey: String) {


    fun getCurrentTime(): Long {
        return MossKV.getSecretKV().getLong(timeKey, MossSDK.getTimestamp())
    }

    fun commitUpdateTime(since: Long) {
        val name = this.javaClass.simpleName
        if (RelayHistorySync2Manager.scope.isActive) {
            RelayHistorySync2Manager.scope.launch {
                DBHelper.inQueueQuery {
                    MossKV.getSecretKV().putLong(timeKey, since)
                    L.i("commitUpdateTime write $name $since")
                }
            }
        }
    }

}

internal object RelationshipAndRoomExtraInfoTimingManager :
    RelayTiming2Manager("time_relationship_and_room_extra_info_fetch_key") {
}

internal object DMMessagesTimingManager :
    RelayTiming2Manager("time_dm_messages_fetch_key") {

}

internal object GroupMessagesTimingManager :
    RelayTiming2Manager("time_group_messages_fetch_key") {

}