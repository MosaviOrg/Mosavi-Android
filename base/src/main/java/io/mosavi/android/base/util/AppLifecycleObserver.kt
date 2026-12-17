package io.mosavi.android.base.util

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

/**
 * App foreground/background state observer
 * Uses ProcessLifecycleOwner to observe the whole app's lifecycle
 */
object AppLifecycleObserver : DefaultLifecycleObserver {

    var isAppInForeground = AppStateManager.isAppInForeground()
        private set

    private val listeners = CopyOnWriteArraySet<AppStateListener>()

    init {
        MainScope().launch {
            ProcessLifecycleOwner.get().lifecycle.addObserver(this@AppLifecycleObserver)
        }
    }

    interface AppStateListener {
        fun onForeground() {}
        fun onBackground() {}
    }

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)
        isAppInForeground = true
        L.i("AppLifecycleObserver App moved to foreground")

        listeners.forEach { it.onForeground() }
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)
        isAppInForeground = false
        L.i("AppLifecycleObserver App moved to background")

        listeners.forEach { it.onBackground() }
    }

    fun addListener(listener: AppStateListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: AppStateListener) {
        listeners.remove(listener)
    }
}