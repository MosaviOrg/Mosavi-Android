package io.mosavi.android.base.util

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner

object AppStateManager {

    fun getAppState(): String {
        val isInForeground = isAppInForeground()
        return if (isInForeground) "Foreground" else "Background"
    }

    fun isAppInForeground(): Boolean {
        return ProcessLifecycleOwner.get().lifecycle
            .currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    fun isAppInBackground(): Boolean {
        return !isAppInForeground()
    }

}