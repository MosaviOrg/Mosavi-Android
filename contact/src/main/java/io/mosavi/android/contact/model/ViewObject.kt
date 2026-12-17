package io.mosavi.android.contact.model

import com.drake.brv.item.ItemHover
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata

data class IndexHover(val index: String) : ItemHover {
    override var itemHover: Boolean = true
}

enum class GroupTransferStatus(status: String) {
    APPLY("apply"),
    AGREE("agree"),
    REJECT("reject"),
    EXPIRE("expire");
}

enum class JoinMode { Public, Stealth }

data class ChannelManagementVO(
    val metadata: ChannelMetadata,
    val owner: ChannelMember?,
)
