package io.mosavi.android.contact.group

import android.os.Bundle
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.sdk.util.L
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno


@RouterAnno(
    host = RouterMap.Contact.Group.Info.HOST_QR_HOST,
    interceptorNames = [RouterCheckInterceptor.GROUP_INFO]
)
class GroupApplyActivity : GroupInfoActivity() {

    @AttrValueAutowiredAnno
    override var pubkeys = arrayOf<String>()

    @AttrValueAutowiredAnno
    override var groupId: String? = null

    @AttrValueAutowiredAnno
    override var action: String? = null

    @AttrValueAutowiredAnno
    override var name: String? = null

    @AttrValueAutowiredAnno
    override var picture: String? = null

    @AttrValueAutowiredAnno
    override var createdAt: Long = 0

    @AttrValueAutowiredAnno
    override var sig: String? = null

    @AttrValueAutowiredAnno
    override var sharedPubkey: String? = null

    @AttrValueAutowiredAnno
    override var version: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.d(groupId)
    }
}