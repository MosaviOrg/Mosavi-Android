package io.mosavi.android.login.util

import androidx.appcompat.app.AppCompatActivity
import io.mosavi.android.login.AppIntroductionActivity


internal object ActivityUtils {

    private val stacks = mutableListOf<AppCompatActivity>()

    fun add(activity: AppCompatActivity) {
        stacks.add(activity)
    }

    fun remove(activity: AppCompatActivity) {
        activity.onBackPressedDispatcher.onBackPressed()
        stacks.remove(activity)
    }

    fun removeIntroductionActivity() {
        stacks.removeIf {
            val isIntro = it is AppIntroductionActivity
            if (isIntro) {
                it.onBackPressedDispatcher.onBackPressed()
            }
            return@removeIf isIntro
        }
    }
}