package io.mosavi.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalRouteWhitelistTest {

    @Test
    fun schemeAllowsPublicEntries() {
        assertTrue(ExternalRouteWhitelist.allowScheme("group_apply", ""))
        assertTrue(ExternalRouteWhitelist.allowScheme("group_apply", null))
        assertTrue(ExternalRouteWhitelist.allowScheme("channel", "/"))
    }

    @Test
    fun schemeBlocksInternalPages() {
        assertFalse(ExternalRouteWhitelist.allowScheme("login", "/switch-account"))
        assertFalse(ExternalRouteWhitelist.allowScheme("contact", "/select"))
        assertFalse(ExternalRouteWhitelist.allowScheme("conversation", "/"))
        assertFalse(ExternalRouteWhitelist.allowScheme(null, null))
    }

    @Test
    fun schemeBlocksMangledPaths() {
        assertFalse(ExternalRouteWhitelist.allowScheme("channel", "%2F"))
        assertFalse(ExternalRouteWhitelist.allowScheme("channel", "/../contact/select"))
        assertFalse(ExternalRouteWhitelist.allowScheme("CHANNEL", "/"))
    }

    @Test
    fun groupInviteAllowsOnlyJoinAction() {
        assertTrue(ExternalRouteWhitelist.allowScheme("group_apply", "", emptyList()))
        assertTrue(ExternalRouteWhitelist.allowScheme("group_apply", "/", listOf("join")))
        assertTrue(ExternalRouteWhitelist.allowScheme("group_apply", "/", listOf("join", "join")))
        listOf(
            "create", "update_name", "update_remark", "update_alias",
            "channel_update_remark", "channel_update_alias", "", "JOIN",
        ).forEach { action ->
            assertFalse(ExternalRouteWhitelist.allowScheme("group_apply", "/", listOf(action)))
            assertFalse(ExternalRouteWhitelist.allowScheme("group_apply", "/", listOf("join", action)))
            assertFalse(ExternalRouteWhitelist.allowScheme("group_apply", "/", listOf(action, "join")))
        }
    }

    @Test
    fun notificationAllowsLandingPagesOnly() {
        assertTrue(ExternalRouteWhitelist.allowNotification("conversation", "/"))
        assertTrue(ExternalRouteWhitelist.allowNotification("contact", "/profile"))
        assertFalse(ExternalRouteWhitelist.allowNotification("contact", "/select"))
        assertFalse(ExternalRouteWhitelist.allowNotification("group_apply", "/"))
    }
}
