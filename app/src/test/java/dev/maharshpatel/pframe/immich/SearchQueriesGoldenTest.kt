package dev.maharshpatel.pframe.immich

import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** F02 section 3 and 7: `PoolQuery` to the `/search/metadata` body, against golden JSON files. */
class SearchQueriesGoldenTest {

    private val now = FakeAppClock().now() // 2026-12-19 09:00 Europe/Lisbon (UTC+0 in December)

    private fun body(photos: Settings.Photos): JsonElement {
        val dto = MetadataSearchDto(filter = SearchQueries.filterOf(PoolQuery.from(photos), now), size = 1000)
        return RetrofitImmichRepository.JSON.encodeToJsonElement(MetadataSearchDto.serializer(), dto)
    }

    private fun golden(name: String): JsonElement =
        Json.parseToJsonElement(SearchQueriesGoldenTest::class.java.getResource("/golden/$name.json")!!.readText())

    @Test
    fun `all photos`() = assertEquals(golden("all-photos"), body(Settings.Photos()))

    @Test
    fun `albums, people and favorites`() = assertEquals(
        golden("albums-people-favorites"),
        body(
            Settings.Photos(
                useAllPhotos = false,
                albumIds = setOf(A2, A1),
                personIds = setOf(P1),
                favoritesOnly = true,
            ),
        ),
    )

    @Test
    fun `favorites only is one branch`() =
        assertEquals(golden("favorites-only"), body(Settings.Photos(useAllPhotos = false, favoritesOnly = true)))

    @Test
    fun `excludes`() = assertEquals(
        golden("excludes"),
        body(Settings.Photos(excludedAlbumIds = setOf(A3), excludedPersonIds = setOf(P2))),
    )

    @Test
    fun `date last 30 days`() =
        assertEquals(golden("last-days-30"), body(Settings.Photos(dateFilter = DateFilter.LastDays(30))))

    @Test
    fun `rating 3`() = assertEquals(golden("rating-3"), body(Settings.Photos(minRating = 3)))

    @Test
    fun `archived on`() = assertEquals(golden("archived-on"), body(Settings.Photos(includeArchived = true)))

    @Test
    fun `between uses whole local days as UTC instants`() {
        val berlin = ZonedDateTime.of(2026, 7, 1, 12, 0, 0, 0, ZoneId.of("Europe/Berlin"))
        val filter = SearchQueries.filterOf(
            PoolQuery.from(Settings.Photos(dateFilter = DateFilter.Between(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)))),
            berlin,
        )
        assertEquals(DateFilterDto(gte = "2026-05-31T22:00:00Z", lte = "2026-06-30T21:59:59.999Z"), filter.takenAt)
        val openEnd = SearchQueries.filterOf(
            PoolQuery.from(Settings.Photos(dateFilter = DateFilter.Between(null, LocalDate.of(2026, 6, 30)))),
            berlin,
        )
        assertEquals(DateFilterDto(gte = null, lte = "2026-06-30T21:59:59.999Z"), openEnd.takenAt)
    }

    /** Fake UUIDv4 ids. */
    companion object {
        const val A1 = "a1111111-1111-4111-8111-111111111111"
        const val A2 = "a2222222-2222-4222-8222-222222222222"
        const val A3 = "a3333333-3333-4333-8333-333333333333"
        const val P1 = "b1111111-1111-4111-8111-111111111111"
        const val P2 = "b2222222-2222-4222-8222-222222222222"
    }
}
