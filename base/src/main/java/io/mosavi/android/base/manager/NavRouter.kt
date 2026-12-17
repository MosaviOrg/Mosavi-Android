package io.mosavi.android.base.manager

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface ChannelRoute : NavKey {

    @Serializable
    data object Intro : ChannelRoute

    @Serializable
    data class CreateOrDetail(
        val isModify: Boolean = false,
        val channelId: String? = null,
    ) : ChannelRoute

    @Serializable
    data object Channels : ChannelRoute

    @Serializable
    data class Management(val channelId: String) : ChannelRoute
}

@Serializable
sealed interface MyRoute : NavKey {

    @Serializable
    data object ChannelPrivacy : MyRoute
}
