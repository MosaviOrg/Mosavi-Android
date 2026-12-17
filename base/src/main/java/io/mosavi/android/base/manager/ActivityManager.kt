package io.mosavi.android.base.manager

import android.app.Activity
import java.util.Stack

object ActivityManager {
    private val activityStack = Stack<Activity>()

    /**
     * Adds an Activity to the stack
     */
    fun pushActivity(activity: Activity) {
        activityStack.push(activity)
    }

    /**
     * Removes the top Activity
     */
    fun popActivity() {
        if (activityStack.isNotEmpty()) {
            val activity = activityStack.pop()
            if (!activity.isFinishing) {
                activity.finish()
            }
        }
    }

    /**
     * Removes the given Activity
     */
    fun removeActivity(activity: Activity) {
        activityStack.remove(activity)
    }

    /**
     * Gets the current top Activity
     */
    fun getCurrentActivity(): Activity? {
        return if (activityStack.isEmpty()) null else activityStack.peek()
    }

    /**
     * Finishes all Activities
     */
    fun finishAll() {
        while (activityStack.isNotEmpty()) {
            val activity = activityStack.pop()
            if (!activity.isFinishing) {
                activity.finish()
            }
        }
    }


    // Remove all activities except the last one
    fun removeAllButLastActivity() {
        if (activityStack.size > 1) {
            // Remove all activities except the top one
            for (i in 0 until activityStack.size - 1) {
                activityStack[i].finish()
            }
            activityStack.subList(0, activityStack.size - 1).clear()
        }
    }
}
