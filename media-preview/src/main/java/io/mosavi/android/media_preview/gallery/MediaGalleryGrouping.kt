package io.mosavi.android.media_preview.gallery

import io.mosavi.android.media_preview.model.PreviewBean
import java.util.Calendar

/**
 * Time grouping for the grid gallery page.
 *
 * The list is in ascending order overall: earlier calendar months -> this month -> this week, newest at the bottom (matches Figma,
 * which is the opposite of the requirements doc's "this week at the top"; the design wins).
 */
sealed class MediaGroup {

    /** From Monday 00:00 this week. */
    object ThisWeek : MediaGroup()

    /** Within this calendar month but not part of ThisWeek. */
    object ThisMonth : MediaGroup()

    /**
     * Calendar months before this month, one group per month.
     *
     * @param startMillis Millis of 00:00 on the 1st of that month; both the group identifier and the time anchor for rendering the title.
     */
    data class Month(val startMillis: Long) : MediaGroup()
}

object MediaGalleryGrouping {

    /**
     * Determines which group a single media item belongs to.
     *
     * @param createdAtSec Message creation time (seconds, same unit as ConversationItemDto.createdAt)
     * @param nowMillis Current time (milliseconds)
     */
    fun groupOf(createdAtSec: Long, nowMillis: Long): MediaGroup {
        val millis = createdAtSec * 1000
        if (millis >= weekStart(nowMillis)) return MediaGroup.ThisWeek
        if (millis >= monthStart(nowMillis)) return MediaGroup.ThisMonth
        return MediaGroup.Month(monthStart(millis))
    }

    /**
     * Builds the complete models for the grid page's RecyclerView: one header item per group, followed by that group's media.
     * Ascending overall -- the earliest month at the top, followed by this month and this week.
     *
     * @param beans Must already be in ascending time order (oldest first)
     * @param title Group title renderer (needs a Context, injected by the caller)
     */
    fun buildModels(
        beans: List<PreviewBean>,
        nowMillis: Long,
        title: (MediaGroup) -> Any,
    ): List<Any> {
        val models = mutableListOf<Any>()
        group(beans, nowMillis).forEach { (group, items) ->
            models.add(title(group))
            models.addAll(items)
        }
        return models
    }

    /**
     * Groups by time.
     *
     * @param beans Must already be in ascending time order (oldest first)
     * @return List of (group, media in that group) in ascending order; adjacent items of the same group are merged; empty input returns an empty list
     */
    fun group(
        beans: List<PreviewBean>,
        nowMillis: Long,
    ): List<Pair<MediaGroup, List<PreviewBean>>> {
        val res = mutableListOf<Pair<MediaGroup, MutableList<PreviewBean>>>()
        beans.forEach { bean ->
            val group = groupOf(bean.createdAt, nowMillis)
            val last = res.lastOrNull()
            if (last != null && last.first == group) {
                last.second.add(bean)
            } else {
                res.add(group to mutableListOf(bean))
            }
        }
        return res
    }

    /** Monday 00:00 this week. Calendar's DAY_OF_WEEK treats Sunday as 1, and Sunday counts as the last day of the previous week. */
    private fun weekStart(nowMillis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        val backDays = (get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
        add(Calendar.DAY_OF_YEAR, -backDays)
        atStartOfDay()
    }.timeInMillis

    /** 00:00 on the 1st of the month containing [millis]. */
    private fun monthStart(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.DAY_OF_MONTH, 1)
        atStartOfDay()
    }.timeInMillis

    private fun Calendar.atStartOfDay() {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
}
