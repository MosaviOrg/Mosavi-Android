package io.mosavi.android.base.model

import android.os.Parcelable
import com.drake.brv.annotaion.ItemOrientation
import com.drake.brv.item.ItemDrag
import kotlinx.parcelize.Parcelize
import java.io.Serializable

@Parcelize
data class CreateMomentsMedia(
    val url: String,
    val type: Int,
    val width: Int,
    val height: Int,
    val duration: Long,
    val thumbnail: String?,
    val cover: String?,
    var showWidth: Int = 0,
    var showHeight: Int = 0,
    override var itemOrientationDrag: Int = ItemOrientation.ALL
) : ItemDrag, Parcelable {
    var accountId: String? = null
}

data class MomentsSquareHeaderData(
    val pubkey: String,
    val defaultFriendsViewScopeDays: Int,
    val strangersCanViewLastTen: Boolean,
    var momentsBackgroundUrl: String,
    var avatar: String? = null,
    var name: String? = null,
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsSquareConfig(
    val headerData: MomentsSquareHeaderData?, //Header image
    var squareCursorCache: String? = null, //API cursor when leaving the Moments square
    var leaveSquareFirstVisiblePosition: Int = -1 //Position of the first fully visible item when leaving the square page
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}