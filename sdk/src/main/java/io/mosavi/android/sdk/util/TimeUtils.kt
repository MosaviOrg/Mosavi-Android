package io.mosavi.android.sdk.util

import android.icu.text.DateFormat
import android.icu.text.DateTimePatternGenerator
import android.icu.text.MessageFormat
import android.icu.text.SimpleDateFormat
import android.icu.util.TimeUnit
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.R
import io.mosavi.android.sdk.cache.BurnCache
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.Timestamp
import okhttp3.Response
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeConstants {
    const val MINUTE_IN_SECONDS: Long = 60
    const val HOUR_IN_SECONDS: Long = 3_600
    const val DAY_IN_SECONDS: Long = 86_400
    const val WEEK_IN_SECONDS: Long = 604_800
    const val MONTH_IN_SECONDS: Long = 2_592_000
    const val YEAR_IN_SECONDS: Long = 31_536_000
}

fun getCurrentTimeInSeconds(): Long = MossSDK.getTimestamp()

object TimeUtils {

    fun millisToSeconds(millis: Long): Long {
        return millis / 1000
    }

    fun getTime(timestamp: Long?): String {
        timestamp?.let {
            val date = Date(timestamp * 1000)
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            return sdf.format(date)
        } ?: run {
            return ""
        }
    }

    fun getYYYYMMDDHHmmssByMs(timestamp: Long): String {
        timestamp?.let {
            val date = Date(timestamp)
            val sdf = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault())
            return sdf.format(date)
        } ?: run {
            return ""
        }
    }

    fun getYYYYMMDDHHmm(timestamp: Long?): String {
        timestamp?.let {
            val date = Date(timestamp * 1000)
            val sdf = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.getDefault())
            return sdf.format(date)
        } ?: run {
            return ""
        }
    }

    fun getYYYYMMDDHHmmByMs(timestamp: Long?): String {
        timestamp?.let {
            val date = Date(timestamp)
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            return sdf.format(date)
        } ?: run {
            return ""
        }
    }

    fun isToday(timestamp: Long): Boolean {
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
        val today = LocalDate.now(zone)
        return date == today
    }

    fun formatTimeOrDate(timestamp: Long): String {
        val formatter = if (isToday(timestamp)) {
            SimpleDateFormat("HH:mm", Locale.getDefault())
        } else {
            SimpleDateFormat("MM-dd", Locale.getDefault())
        }
        return formatter.format(Date(timestamp))
    }

    fun getYYYY(timestamp: Long): String {
        val date = Date(timestamp)
        val sdf = SimpleDateFormat("yyyy", Locale.getDefault())
        return sdf.format(date)
    }

    fun getYYYYMM(timestamp: Long): String {
        val date = Date(timestamp)
        val sdf = SimpleDateFormat("yyyy/MM", Locale.getDefault())
        return sdf.format(date)
    }

    fun get3DayAgo(): Long {
        return MossSDK.getTimestamp() - 60 * 60 * 24 * 3
    }

    fun conversationRoomTime(timestamp: Long?): String {
        timestamp?.let {
            val date = Date(timestamp * 1000)
            val cur = MossSDK.getTimestamp()
            if (oneDayAround(cur, timestamp)) {
                return messageTime(timestamp)
            } else if (oneYearAround(cur, timestamp)) {
                val pattern = DateTimePatternGenerator.getInstance(Locale.getDefault())
                    .getBestPattern(DateFormat.MONTH_DAY)
                return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
            } else {
                val pattern = DateTimePatternGenerator.getInstance(Locale.getDefault())
                    .getBestPattern(DateFormat.YEAR_MONTH_DAY)
                return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
            }
        } ?: run {
            return ""
        }
    }

    fun messageTime(timestamp: Long?): String {
        timestamp?.let {
            val is24 = android.text.format.DateFormat.is24HourFormat(MossSDK.getContext())
            val date = Date(timestamp * 1000)
            val pattern = DateTimePatternGenerator.getInstance(Locale.getDefault())
                .getBestPattern(if (is24) DateFormat.HOUR24_MINUTE else DateFormat.HOUR_MINUTE)
            return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
        } ?: run {
            return ""
        }
    }

    fun messageDate(timestamp: Long?): String {
        timestamp?.let {
            val date = Date(timestamp * 1000)
            val pattern = DateTimePatternGenerator.getInstance(Locale.getDefault())
                .getBestPattern(DateFormat.MONTH_DAY)
            return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
        } ?: run {
            return ""
        }
    }

    private fun oneYearAround(curTime: Long, nextTime: Long): Boolean {
        val fmt = SimpleDateFormat("yyyy")
        return fmt.format(curTime * 1000).equals(fmt.format(nextTime * 1000))
    }

    fun oneDayAround(curTime: Long, nextTime: Long): Boolean {
        val fmt = SimpleDateFormat("yyyyMMdd")
        return fmt.format(curTime * 1000).equals(fmt.format(nextTime * 1000))
    }

    fun formatMilliseconds(milliseconds: Long): String {
        val minutes = (milliseconds / 1000) / 60
        val seconds = (milliseconds / 1000) % 60
        return String.format("%02d:%02d", minutes, seconds)
    }

    fun saveServerTime(response: Response) {
        if (response.isSuccessful) {
            val t = response.body?.string()?.fromJson<ApiResponse<Timestamp>>()
            t?.data?.timestamp?.let {
                val deviceTime = System.currentTimeMillis() / 1000
                val interval = it - deviceTime
                TimestampHolder.interval = interval
                MossSDK.setTimestampInterval(interval)
                L.i("device timestamp $deviceTime net timestamp $it interval: $interval")
            }
            L.i("local timestamp: ${MossSDK.getTimestamp()}")
        }
    }

    fun secondsToHours(seconds: Long): String {
        val hours = seconds / 3600.0
        return String.format("%.2f", hours)
    }

    fun getLastTimestampByMonth(timestamp: Long): Long {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timestamp
        calendar.add(Calendar.MONTH, 1)
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        calendar.add(Calendar.SECOND, -1)
        return calendar.timeInMillis
    }

    fun getLastTimestampByYear(timestamp: Long): Long {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timestamp
        calendar.set(Calendar.MONTH, Calendar.JANUARY)
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    fun parseTTL(ttl: Long?): Triple<Long, String, String> {
        try {
            val locale = MossSDK.getCurrentActivity()?.resources?.configuration?.locales?.get(0)
                ?: Locale.getDefault()
            ttl ?: return Triple(
                5, TimeUnit.MINUTE.subtype.lowercase(), MessageFormat(
                    getStr(R.string.chat_disappear_msg_time_unit_minute_plural), locale
                ).format(mapOf("count" to 300 / BurnCache.MINUTE_SECONDS))
            )
            return if (ttl >= BurnCache.WEEK_SECONDS) {
                val weeks = ttl / BurnCache.WEEK_SECONDS
                Triple(
                    weeks, TimeUnit.WEEK.subtype.lowercase(), MessageFormat(
                        getStr(R.string.chat_disappear_msg_time_unit_week_plural), locale
                    ).format(mapOf("count" to weeks))
                )
            } else if (ttl >= BurnCache.DAY_SECONDS) {
                val days = ttl / BurnCache.DAY_SECONDS
                Triple(
                    days, TimeUnit.DAY.subtype.lowercase(), MessageFormat(
                        getStr(R.string.chat_disappear_msg_time_unit_day_plural), locale
                    ).format(mapOf("count" to days))
                )
            } else if (ttl >= BurnCache.HOUR_SECONDS) {
                val hours = ttl / BurnCache.HOUR_SECONDS
                Triple(
                    hours, TimeUnit.HOUR.subtype.lowercase(), MessageFormat(
                        getStr(R.string.chat_disappear_msg_time_unit_hour_plural), locale
                    ).format(mapOf("count" to hours))
                )
            } else if (ttl >= BurnCache.MINUTE_SECONDS) {
                val weeks = ttl / BurnCache.MINUTE_SECONDS
                Triple(
                    weeks, TimeUnit.MINUTE.subtype.lowercase(), MessageFormat(
                        getStr(R.string.chat_disappear_msg_time_unit_minute_plural), locale
                    ).format(mapOf("count" to weeks))
                )
            } else {
                val seconds = ttl / BurnCache.SECONDS
                Triple(
                    seconds, TimeUnit.SECOND.subtype.lowercase(), MessageFormat(
                        getStr(R.string.chat_disappear_msg_time_unit_second_plural), locale
                    ).format(mapOf("count" to seconds))
                )
            }
        } catch (e: Throwable) {
            L.reportLog("parseTTL error ${e.stackTraceToString()}")
            return Triple(5, TimeUnit.MINUTE.subtype.lowercase(), "")
        }
    }

    fun parseTimeInDay(ttl: Long, locale: Locale? = null): String {
        val loc = locale ?: Locale.getDefault()
        try {
            return if (ttl >= BurnCache.HOUR_SECONDS) {
                val result =
                    String.format("%.2f", ttl.toDouble() / BurnCache.HOUR_SECONDS).toDouble()
                MessageFormat(
                    getStr(R.string.chat_disappear_msg_time_unit_hour_plural), loc
                ).format(mapOf("count" to result))
            } else if (ttl >= BurnCache.MINUTE_SECONDS) {
                val result =
                    String.format("%.2f", ttl.toDouble() / BurnCache.MINUTE_SECONDS).toDouble()
                MessageFormat(
                    getStr(R.string.chat_disappear_msg_time_unit_minute_plural), loc
                ).format(mapOf("count" to result))
            } else {
                val result = String.format("%.2f", ttl.toDouble() / BurnCache.SECONDS).toDouble()
                MessageFormat(
                    getStr(R.string.chat_disappear_msg_time_unit_second_plural), loc
                ).format(mapOf("count" to result))
            }
        } catch (e: Throwable) {
            L.reportLog("parseTimeInDay error ${e.stackTraceToString()}")
            return ""
        }
    }


    fun getMomentsPostTime(timestamp: Long): String {
        val locale = MossSDK.getCurrentActivity()?.resources?.configuration?.locales?.get(0)
            ?: Locale.getDefault()
        val now = System.currentTimeMillis()
        val diff = now - timestamp

        val minute = 60 * 1000
        val hour = 60 * minute
        val day = 24 * hour
        try {
            return when {
                diff < hour -> {
                    val minutes = (diff / minute).coerceAtLeast(1) // At least 1 minute
                    MessageFormat(
                        getStr(R.string.moments_feed_post_published_time_minutes_icu), locale
                    ).format(mapOf("count" to minutes))
                }

                diff < day -> {
                    val hours = diff / hour
                    MessageFormat(
                        getStr(R.string.moments_feed_post_published_time_hours_icu), locale
                    ).format(mapOf("count" to hours))
                }
                // <-- when diff >= day, count by calendar days
                else -> {
                    try {
                        // Prefer java.time (API 26+): convert to LocalDate in the system time zone, then compare days
                        val zone = ZoneId.systemDefault()
                        val nowDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                        val postDate = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()

                        val daysBetween = ChronoUnit.DAYS.between(postDate, nowDate) // Calendar day difference
                        if (daysBetween == 1L) {
                            getStr(R.string.moments_feed_post_published_time_yesterday)
                        } else {
                            // daysBetween may be negative (future time), but treat it as at least 1 day here
                            val days = daysBetween.coerceAtLeast(1).toLong()
                            MessageFormat(
                                getStr(R.string.moments_feed_post_published_time_days_icu), locale
                            ).format(mapOf("count" to days))
                        }
                    } catch (t: Throwable) {
                        // Fallback: on low APIs (no java.time) use Calendar to compare calendar days
                        val nowCal = Calendar.getInstance()
                        val postCal = Calendar.getInstance().apply { timeInMillis = timestamp }

                        val isYesterday =
                            nowCal.get(Calendar.YEAR) == postCal.get(Calendar.YEAR) && nowCal.get(
                                Calendar.DAY_OF_YEAR
                            ) - postCal.get(Calendar.DAY_OF_YEAR) == 1

                        if (isYesterday) {
                            getStr(R.string.moments_feed_post_published_time_yesterday)
                        } else {
                            val days = (diff / day).coerceAtLeast(1)
                            MessageFormat(
                                getStr(R.string.moments_feed_post_published_time_days_icu), locale
                            ).format(mapOf("count" to days))
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            L.reportLog("getMomentsPostTime error ${e.stackTraceToString()}")
            return ""
        }
    }

    fun isWithinValidPeriod(t1: Long, t2: Long): Boolean {
        return t1 < t2 && (t2 - t1) <= RemoteConfigUtils.getChatConfig().delayReeditDuration * 1000
    }

    object TimestampHolder {
        @Volatile
        var interval: Long? = null
    }

}
