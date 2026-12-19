package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.model.AlbumSummary
import dev.maharshpatel.pframe.core.model.PersonSummary
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.SemVer
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import java.time.Instant
import java.time.LocalDateTime

/**
 * Fixed sample data used by the fakes and by Compose previews. Contains no real server data.
 */
object SampleData {

    /** Server URL used in fakes and tests (index rule 9). */
    const val SERVER_URL = "https://immich.test"

    /** API key used in fakes and tests (index rule 9). */
    const val API_KEY = "test-key"

    /** 12 photos: 8 landscape, 4 portrait, the last two are memories. */
    val photos: List<PhotoRef> = List(12) { i ->
        val portrait = i % 3 == 2
        PhotoRef(
            id = "asset-%02d".format(i),
            width = if (portrait) 3000 else 4000,
            height = if (portrait) 4000 else 3000,
            takenAt = LocalDateTime.of(2015 + i % 10, 1 + i % 12, 1 + i, 10, 0),
            isMemory = i >= 10,
        )
    }

    /** Details for [photos], by id. */
    val details: Map<String, PhotoDetail> = photos.associate { ref ->
        ref.id to PhotoDetail(
            id = ref.id,
            takenAt = ref.takenAt,
            city = "Lisbon",
            state = null,
            country = "Portugal",
            description = "Sample photo ${ref.id}",
            people = listOf("Alex", "Sam"),
            orientation = 1,
        )
    }

    /** Four albums, one shared. */
    val albums: List<AlbumSummary> = listOf(
        AlbumSummary("album-1", "Holidays", 1234, "asset-00", shared = false),
        AlbumSummary("album-2", "Family", 567, "asset-01", shared = true),
        AlbumSummary("album-3", "Garden", 89, null, shared = false),
        AlbumSummary("album-4", "Zoë's birthday", 42, "asset-03", shared = false),
    )

    /** Three named people. */
    val people: List<PersonSummary> = listOf(
        PersonSummary("person-1", "Alex"),
        PersonSummary("person-2", "Sam"),
        PersonSummary("person-3", "Zoë"),
    )

    /** A passed Test connection. */
    val serverInfo = ServerInfo(SemVer(3, 4, 2), "Sample User", "user@example.com", emptyList())

    /** Mild sunny weather. */
    val weather = WeatherNow(
        temp = 18.4, high = 21.0, low = 11.5, unit = Units.Metric,
        code = 1, isDay = true, fetchedAt = Instant.parse("2026-12-19T09:00:00Z"),
    )

    /** Two place matches for "Lis". */
    val places: List<PlaceMatch> = listOf(
        PlaceMatch(2267057, "Lisbon", "Lisbon", "Portugal", 38.71667, -9.13333, "Europe/Lisbon"),
        PlaceMatch(4999311, "Lisbon", "Michigan", "United States", 43.0, -85.0, "America/Detroit"),
    )
}
