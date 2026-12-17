package io.mosavi.android.contact.channel

import android.content.Intent
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.res.ChannelMetadataRes
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.InterceptorAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.RouterInterceptor
import com.xiaojinzi.component.impl.RouterResult
import com.xiaojinzi.component.support.ParameterSupport

@InterceptorAnno(value = RouterCheckInterceptor.CHANNEL_INFO_INTERCEPTOR)
class ChannelInfoInterceptor : RouterInterceptor {
    override suspend fun intercept(chain: RouterInterceptor.Chain): RouterResult {
        val request = chain.request()
        var channelId = ParameterSupport.getQueryString(
            request.bundle, RouterMap.Contact.Channel.Params.CHANNEL_ID
        )
        if (channelId.isNullOrEmpty()) {
            channelId = request.bundle.getString(RouterMap.Contact.Channel.Params.CHANNEL_ID)
        }
        val metadata =
            request.bundle.getParcelable<ChannelMetadataRes>(RouterMap.Contact.Channel.Params.CHANNEL_METADATA)
        if (metadata != null) {
            channelId = metadata.channelId
        }
        if (channelId.isNullOrEmpty()) {
            throw Exception("fetch channel $channelId is null")
        }
        val m = ChannelMemberRepo.instance.query(
            channelId, UserManager.getCurrentUserProfile()?.pubkey ?: ""
        )
        if (m != null) {
            Router.with(request.context).host(RouterMap.Conversation.HOST)
                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .path(RouterMap.Conversation.Detail.PATH)
                .putString(RouterMap.Conversation.Detail.Params.PUBKEY, channelId).putInt(
                    RouterMap.Conversation.Detail.Params.TYPE,
                    RouterMap.Conversation.Detail.Type.CHANNEL
                ).forward()
            throw Exception("has been joined channel")
        } else if (metadata == null) {
            val act = request.aliveActivity
            act?.showLoadingDialog()
            ChannelRepository.getChannel(channelId).catchApiHttpException {
                act?.dismissLoadingDialog()
                Toaster.show(ApiError.convert(it).message)
                throw Exception("fetch channel $channelId detail failed ${it.code}")
            }.collect {
                act?.dismissLoadingDialog()
                request.bundle.putParcelable(
                    RouterMap.Contact.Channel.Params.CHANNEL_METADATA, it.metadata
                )
            }
        }
        return chain.proceed(request = request)
    }
}