package io.mosavi.android

import io.mosavi.android.base.manager.RouterMap

/**
 * Whitelist of routes reachable from external entry points. MainActivity is the LAUNCHER and must be exported, so third parties can forge any
 * action / data to launch it. Any host + path not on the whitelist is dropped, to prevent jumping straight into internal pages such as login or contact pickers.
 *
 * Matched exactly on encodedPath without normalization: encoded or `../`-style variants never match; deny by default.
 */
internal object ExternalRouteWhitelist {

    /** {APP_SCHEME}:// external links: group invites, channels (aligned with the iOS AppScheme whitelist). */
    private val SCHEME_ROUTES = setOf(
        RouterMap.Contact.Group.Info.HOST_QR_HOST to "/",
        RouterMap.Contact.Channel.HOST to "/",
    )

    /** Notification actions: only landing pages that NotificationService.createNotification generates. */
    private val NOTIFICATION_ROUTES = setOf(
        RouterMap.Conversation.HOST to RouterMap.Conversation.Detail.PATH,
        RouterMap.Contact.HOST to RouterMap.Contact.Profile.PATH,
    )

    /** actions are all decoded action values in the URI; each is checked to reject duplicate parameters smuggling in internal modes. */
    fun allowScheme(
        host: String?,
        encodedPath: String?,
        actions: List<String> = emptyList(),
    ): Boolean =
        (host to norm(encodedPath)) in SCHEME_ROUTES &&
            (host != RouterMap.Contact.Group.Info.HOST_QR_HOST ||
                actions.all { it == RouterMap.Contact.Group.Info.Action.JOIN })

    fun allowNotification(host: String?, encodedPath: String?): Boolean =
        (host to norm(encodedPath)) in NOTIFICATION_ROUTES

    private fun norm(path: String?) = if (path.isNullOrEmpty()) "/" else path
}
