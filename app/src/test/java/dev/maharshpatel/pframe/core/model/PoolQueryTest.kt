package dev.maharshpatel.pframe.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PoolQueryTest {

    @Test
    fun defaultsGiveAllPhotosWithNoFilters() {
        val q = PoolQuery.from(Settings().photos)
        assertEquals(PoolQuery(), q)
        assertTrue(q.allPhotos)
        assertTrue(q.albumIds.isEmpty())
        assertTrue(q.personIds.isEmpty())
        assertFalse(q.favorites)
        assertFalse(q.includeArchived)
        assertTrue(q.excludedAlbumIds.isEmpty())
        assertTrue(q.excludedPersonIds.isEmpty())
        assertEquals(DateFilter.None, q.dateFilter)
        assertEquals(null, q.minRating)
    }

    @Test
    fun allPhotosIgnoresSourcesButKeepsExclusionsAndFilters() {
        val q = PoolQuery.from(
            Settings.Photos(
                useAllPhotos = true,
                albumIds = setOf("a"),
                personIds = setOf("p"),
                favoritesOnly = true,
                includeArchived = true,
                excludedAlbumIds = setOf("x2", "x1"),
                excludedPersonIds = setOf("y"),
                dateFilter = DateFilter.LastDays(30),
                minRating = 3,
            ),
        )
        assertEquals(
            PoolQuery(
                allPhotos = true,
                includeArchived = true,
                excludedAlbumIds = listOf("x1", "x2"),
                excludedPersonIds = listOf("y"),
                dateFilter = DateFilter.LastDays(30),
                minRating = 3,
            ),
            q,
        )
    }

    @Test
    fun chosenSourcesAreSortedAndUsed() {
        val q = PoolQuery.from(
            Settings.Photos(useAllPhotos = false, albumIds = setOf("b", "a"), personIds = setOf("p"), favoritesOnly = true),
        )
        assertFalse(q.allPhotos)
        assertEquals(listOf("a", "b"), q.albumIds)
        assertEquals(listOf("p"), q.personIds)
        assertTrue(q.favorites)
    }

    @Test
    fun favoritesAloneIsASource() {
        val q = PoolQuery.from(Settings.Photos(useAllPhotos = false, favoritesOnly = true))
        assertFalse(q.allPhotos)
        assertTrue(q.favorites)
    }

    @Test
    fun noSourcesFallsBackToAllPhotos() {
        assertTrue(PoolQuery.from(Settings.Photos(useAllPhotos = false)).allPhotos)
    }

    @Test
    fun badRatingIsDropped() {
        assertEquals(null, PoolQuery.from(Settings.Photos(minRating = 0)).minRating)
        assertEquals(null, PoolQuery.from(Settings.Photos(minRating = 6)).minRating)
        assertEquals(5, PoolQuery.from(Settings.Photos(minRating = 5)).minRating)
    }

    @Test
    fun orderAndMemoriesDoNotChangeTheQuery() {
        val a = PoolQuery.from(Settings.Photos())
        val b = PoolQuery.from(Settings.Photos(order = PhotoOrder.NewestFirst, memories = MemoriesMode.Off, refreshHours = 6))
        assertEquals(a.toStableJson(), b.toStableJson())
    }

    @Test
    fun stableJsonIsIndependentOfSetOrder() {
        val a = PoolQuery.from(Settings.Photos(useAllPhotos = false, albumIds = linkedSetOf("1", "2", "3")))
        val b = PoolQuery.from(Settings.Photos(useAllPhotos = false, albumIds = linkedSetOf("3", "1", "2")))
        assertEquals(a.toStableJson(), b.toStableJson())
        val c = PoolQuery.from(Settings.Photos(dateFilter = DateFilter.Between(LocalDate.of(2020, 1, 1), null)))
        assertNotEquals(a.toStableJson(), c.toStableJson())
        assertTrue(c.toStableJson().contains("2020-01-01"))
    }
}
