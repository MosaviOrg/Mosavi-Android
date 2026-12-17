package io.mosavi.android.service_interface.conversation

import android.app.Activity

interface MessageForwardService {

    /**
     * Starts the message forwarding flow: writes the forward cache and opens the contact multi-select page.
     * Handles burnAt + RemoteConfig blocking internally; when blocked, only shows a toast without navigating.
     */
    fun forward(activity: Activity, param: ForwardMessageParam)
}
