package io.mosavi.android.contact.util

import io.mosavi.android.base.activity.BaseActivity

internal object ActivityUtils {

    private val stacks = mutableListOf<BaseActivity<*>>()

    fun add(activity: BaseActivity<*>) {
        stacks.add(activity)
    }

    fun remove(activity: BaseActivity<*>) {
        stacks.remove(activity)
    }

    fun clear() {
        stacks.forEach { it.finish() }
        stacks.clear()
    }

}