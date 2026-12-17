package io.mosavi.android.search.util

import io.mosavi.android.search.SearchActivity

internal object SearchActivityUtils {

    private val stacks = mutableListOf<SearchActivity>()

    fun add(activity: SearchActivity) {
        stacks.add(activity)
    }

    fun remove(activity: SearchActivity) {
        stacks.remove(activity)
    }

    fun remove(traceId: String?) {
        val iterator = stacks.iterator()
        while (iterator.hasNext()) {
            val stack = iterator.next()
            if (stack.traceId == traceId) {
                stack.onBackPressedDispatcher.onBackPressed()
                iterator.remove()
            }
        }
    }

    fun isOnly(traceId: String?): Boolean {
        return stacks.count { it.traceId == traceId } == 1
    }

    fun isFirstLoaded(): Boolean {
        return stacks.size == 1
    }

}