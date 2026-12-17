package io.mosavi.android.contact.group

import android.content.Intent
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.widget.LoadingDialog
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.L
import com.xiaojinzi.component.anno.InterceptorAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.RouterInterceptor
import com.xiaojinzi.component.impl.RouterRequest
import com.xiaojinzi.component.impl.RouterResult
import com.xiaojinzi.component.support.ParameterSupport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@InterceptorAnno(value = RouterCheckInterceptor.GROUP_INFO)
class GroupInfoInterceptor : RouterInterceptor {

    private val conversationObserverId = UUID.randomUUID().toString()
    private var loading: LoadingDialog? = null


    override suspend fun intercept(chain: RouterInterceptor.Chain): RouterResult {
        val request = chain.request()
        var groupId = request.bundle.getString(RouterMap.Contact.Group.Params.GROUP_ID)
        val action = request.bundle.getString(RouterMap.Contact.Group.Info.Params.ACTION)
        var createAt = ParameterSupport.getQueryLong(
            request.bundle, RouterMap.Contact.Group.Info.Params.CREATED_AT, 0
        )
        if (createAt == null || createAt == 0L) {
            createAt = request.bundle.getLong(RouterMap.Contact.Group.Info.Params.CREATED_AT, 0)
        }

        var sharedPubkey = ParameterSupport.getQueryString(
            request.bundle, RouterMap.Contact.Group.Info.Params.SHARED_PUB_KEY
        )
        if (sharedPubkey.isNullOrEmpty()) {
            sharedPubkey =
                request.bundle.getString(RouterMap.Contact.Group.Info.Params.SHARED_PUB_KEY)
        }
        var sig =
            ParameterSupport.getQueryString(request.bundle, RouterMap.Contact.Group.Info.Params.SIG)
        if (sig.isNullOrEmpty()) {
            sig = request.bundle.getString(RouterMap.Contact.Group.Info.Params.SIG)
        }
        var from = ParameterSupport.getQueryString(
            request.bundle, RouterMap.Contact.Group.Info.Params.FROM
        )
        if (from.isNullOrEmpty()) {
            from = request.bundle.getString(RouterMap.Contact.Group.Info.Params.FROM)
        }
        ParameterSupport.getQueryString(
            request.bundle, RouterMap.Contact.Group.Params.GROUP_ID, null
        )?.let {
            groupId = it
        }
        if (action == RouterMap.Contact.Group.Info.Action.JOIN || (createAt > 0)) {
            val has =
                GroupMemberRepo.instance.hasMe(groupId, UserManager.getCurrentUserProfile()?.pubkey)
            if (has == true) {
                openConversation(request, groupId)
                throw Exception("has been joined group")
            }
        }
        return chain.proceed(request = request)
    }

    private fun dismissDialog() {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                loading?.dismiss()
                loading = null
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    private suspend fun openConversation(
        request: RouterRequest,
        groupId: String?,
        delayTime: Long = 0,
    ) {
        if (delayTime != 0L) {
            delay(delayTime)
        }
        Router.with(request.context).host(RouterMap.Conversation.HOST)
            .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).path(RouterMap.Conversation.Detail.PATH)
            .putString(RouterMap.Conversation.Detail.Params.PUBKEY, groupId).putInt(
                RouterMap.Conversation.Detail.Params.TYPE, RouterMap.Conversation.Detail.Type.GROUP
            ).await()
        ConversationRepo.instance.observer.removeObserver(conversationObserverId)
        dismissDialog()
    }

}