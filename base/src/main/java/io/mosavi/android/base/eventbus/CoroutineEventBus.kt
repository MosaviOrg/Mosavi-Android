package io.mosavi.android.base.eventbus

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.onStart
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

object CoroutineEventBus {

    // Non-sticky event flow
    private val eventFlows = ConcurrentHashMap<KClass<*>, MutableSharedFlow<Any>>()

    // Sticky event cache
    private val stickyEvents = ConcurrentHashMap<KClass<*>, Any>()

    /**
     * Sends an event (suspending)
     */
    suspend fun post(event: Any) {
        getOrCreateFlow(event::class).emit(event)
    }

    /**
     * Tries to send (non-suspending)
     */
    fun tryPost(event: Any) {
        getOrCreateFlow(event::class).tryEmit(event)
    }

    /**
     * Sends a sticky event (suspending)
     */
    suspend fun postSticky(event: Any) {
        stickyEvents[event::class] = event
        getOrCreateFlow(event::class).emit(event)
    }

    /**
     * Tries to send a sticky event (non-suspending)
     */
    fun tryPostSticky(event: Any) {
        stickyEvents[event::class] = event
        getOrCreateFlow(event::class).tryEmit(event)
    }

    /**
     * Subscribes to events (non-sticky)
     */
    fun <T : Any> subscribe(eventType: KClass<T>): Flow<T> {
        return getOrCreateFlow(eventType).filterIsInstance(eventType)
    }

    /**
     * Subscribes to sticky events (receives the last sent one first, then new events)
     */
    fun <T : Any> subscribeSticky(eventType: KClass<T>): Flow<T> {
        val sticky = stickyEvents[eventType]
        val flow = getOrCreateFlow(eventType).filterIsInstance(eventType)
        return if (sticky != null) {
            flow.onStart { emit(sticky as T) }
        } else {
            flow
        }
    }

    @Synchronized
    private fun getOrCreateFlow(eventType: KClass<*>): MutableSharedFlow<Any> {
        return eventFlows.getOrPut(eventType) {
            MutableSharedFlow(extraBufferCapacity = 64)
        }
    }

    /**
     * Clears all sticky event caches (e.g. on logout / subscription reset)
     */
    fun clearStickyEvents() {
        stickyEvents.clear()
    }
}