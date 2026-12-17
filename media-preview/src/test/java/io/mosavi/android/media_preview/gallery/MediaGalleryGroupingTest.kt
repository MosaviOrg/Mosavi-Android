package io.mosavi.android.media_preview.gallery

import io.mosavi.android.media_preview.model.PreviewBean
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class MediaGalleryGroupingTest {

    /** 2026-08-26 is a Wednesday; Monday of that week is 2026-08-24. */
    private val now = millis(2026, 8, 26, 12)

    @Test
    fun `this week starts at Monday midnight`() {
        assertEquals(MediaGroup.ThisWeek, groupOf(2026, 8, 26, 12))
        assertEquals(MediaGroup.ThisWeek, groupOf(2026, 8, 24, 0))
    }

    @Test
    fun `Sunday before this Monday belongs to this month`() {
        assertEquals(MediaGroup.ThisMonth, groupOf(2026, 8, 23, 23))
        assertEquals(MediaGroup.ThisMonth, groupOf(2026, 8, 1, 0))
    }

    @Test
    fun `months before this month are grouped by calendar month`() {
        assertEquals(MediaGroup.Month(millis(2026, 7, 1, 0)), groupOf(2026, 7, 31, 23))
        assertEquals(MediaGroup.Month(millis(2026, 7, 1, 0)), groupOf(2026, 7, 1, 0))
    }

    @Test
    fun `crossing the year falls into that month of last year`() {
        assertEquals(MediaGroup.Month(millis(2025, 12, 1, 0)), groupOf(2025, 12, 25, 8))
    }

    @Test
    fun `this month group can be empty when this Monday falls in last month`() {
        // 2026-09-02 is a Wednesday and Monday is 08-31: 08-31 belongs to this week, 08-15 falls straight into the "August 2026" group
        val wed = millis(2026, 9, 2, 12)
        assertEquals(
            MediaGroup.ThisWeek,
            MediaGalleryGrouping.groupOf(seconds(millis(2026, 8, 31, 10)), wed),
        )
        assertEquals(
            MediaGroup.Month(millis(2026, 8, 1, 0)),
            MediaGalleryGrouping.groupOf(seconds(millis(2026, 8, 15, 10)), wed),
        )
    }

    @Test
    fun `adjacent items of the same group merge and keep input order`() {
        // Ascending input: oldest first
        val beans = listOf(
            bean(2026, 7, 2, 9),
            bean(2026, 7, 20, 9),
            bean(2026, 8, 10, 9),
            bean(2026, 8, 24, 9),
            bean(2026, 8, 26, 12),
        )

        val groups = MediaGalleryGrouping.group(beans, now)

        assertEquals(3, groups.size)
        assertEquals(MediaGroup.Month(millis(2026, 7, 1, 0)), groups[0].first)
        assertEquals(listOf(beans[0], beans[1]), groups[0].second)
        assertEquals(MediaGroup.ThisMonth, groups[1].first)
        assertEquals(1, groups[1].second.size)
        assertEquals(MediaGroup.ThisWeek, groups[2].first)
        assertEquals(2, groups[2].second.size)
    }

    @Test
    fun `models put the earliest month on top and this week at the bottom with each header followed by its media`() {
        val july = bean(2026, 7, 20, 9)
        val thisMonth = bean(2026, 8, 10, 9)
        val thisWeek = bean(2026, 8, 26, 12)

        val models = MediaGalleryGrouping.buildModels(
            listOf(july, thisMonth, thisWeek), now,
        ) { group -> group }

        assertEquals(
            listOf(
                MediaGroup.Month(millis(2026, 7, 1, 0)), july,
                MediaGroup.ThisMonth, thisMonth,
                MediaGroup.ThisWeek, thisWeek,
            ),
            models,
        )
    }

    @Test
    fun `empty list produces no groups`() {
        assertEquals(emptyList<Pair<MediaGroup, List<PreviewBean>>>(), MediaGalleryGrouping.group(emptyList(), now))
    }

    private fun groupOf(year: Int, month: Int, day: Int, hour: Int): MediaGroup =
        MediaGalleryGrouping.groupOf(seconds(millis(year, month, day, hour)), now)

    private fun bean(year: Int, month: Int, day: Int, hour: Int): PreviewBean =
        PreviewBean().apply { createdAt = seconds(millis(year, month, day, hour)) }

    private fun seconds(millis: Long): Long = millis / 1000

    private fun millis(year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis
}
