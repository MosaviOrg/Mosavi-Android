package io.mosavi.android.sdk.cache

import android.icu.util.TimeUnit
import io.mosavi.android.sdk.R
import io.mosavi.android.sdk.model.res.BurnConfig
import io.mosavi.android.sdk.model.res.BurnCustomTime
import io.mosavi.android.sdk.model.res.BurnDefaultTime

object BurnCache {

    const val SECONDS = 1L
    const val MINUTE_SECONDS = 60L
    const val HOUR_SECONDS = 60 * MINUTE_SECONDS
    const val DAY_SECONDS = 24 * HOUR_SECONDS
    const val WEEK_SECONDS = 7 * DAY_SECONDS

    const val DEFAULT_BURN_TTL = 5 * MINUTE_SECONDS
    const val MAX_BURN_TTL = 4 * WEEK_SECONDS

    val burnConfig: BurnConfig by lazy {
        val defaultTimes = mutableListOf<BurnDefaultTime>()
        defaultTimes.add(BurnDefaultTime(MAX_BURN_TTL))
        defaultTimes.add(BurnDefaultTime(WEEK_SECONDS))
        defaultTimes.add(BurnDefaultTime(DAY_SECONDS))
        defaultTimes.add(BurnDefaultTime(8 * HOUR_SECONDS))
        defaultTimes.add(BurnDefaultTime(HOUR_SECONDS))
        defaultTimes.add(BurnDefaultTime(DEFAULT_BURN_TTL))
        val customTimes = mutableListOf<BurnCustomTime>()
        customTimes.add(
            BurnCustomTime(
                listOf(5, 59),
                TimeUnit.MINUTE.subtype.lowercase(),
                R.string.chat_disappear_msg_time_unit_minute_generic
            )
        )
        customTimes.add(
            BurnCustomTime(
                listOf(1, 23),
                TimeUnit.HOUR.subtype.lowercase(),
                R.string.chat_disappear_msg_time_unit_hour_generic
            )
        )
        customTimes.add(
            BurnCustomTime(
                listOf(1, 6),
                TimeUnit.DAY.subtype.lowercase(),
                R.string.chat_disappear_msg_time_unit_day_generic
            )
        )
        customTimes.add(
            BurnCustomTime(
                listOf(1, 4),
                TimeUnit.WEEK.subtype.lowercase(),
                R.string.chat_disappear_msg_time_unit_week_generic
            )
        )
        BurnConfig(defaultTimes, customTimes)
    }

}