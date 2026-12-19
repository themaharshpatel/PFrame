package dev.maharshpatel.pframe.immich

import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.PoolQuery
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Turns a [PoolQuery] into Immich's `SearchFilter` (F02 section 3). Pure. */
internal object SearchQueries {

    /** Asset type of photos (SRC-9). */
    const val IMAGE = "IMAGE"
    private const val VISIBILITY_TIMELINE = "timeline"
    private const val VISIBILITY_ARCHIVE = "archive"

    /**
     * The `filter` for [query].
     *
     * @param now current time; `LastDays(n)` starts at local midnight `n` days before today, and
     *   `Between` uses whole local days. Both ends are sent as UTC instants.
     */
    fun filterOf(query: PoolQuery, now: ZonedDateTime): SearchFilterDto {
        val branches = buildList {
            if (!query.allPhotos) {
                if (query.albumIds.isNotEmpty()) add(SearchFilterBranchDto(albumIds = IdsFilterDto(any = query.albumIds)))
                if (query.personIds.isNotEmpty()) add(SearchFilterBranchDto(personIds = IdsFilterDto(any = query.personIds)))
                if (query.favorites) add(SearchFilterBranchDto(isFavorite = BoolFilterDto(true)))
            }
        }
        return SearchFilterDto(
            type = EnumFilterDto(eq = IMAGE),
            visibility = if (query.includeArchived) {
                EnumFilterDto(anyOf = listOf(VISIBILITY_TIMELINE, VISIBILITY_ARCHIVE))
            } else {
                EnumFilterDto(eq = VISIBILITY_TIMELINE)
            },
            albumIds = query.excludedAlbumIds.takeIf { it.isNotEmpty() }?.let { IdsFilterDto(none = it) },
            personIds = query.excludedPersonIds.takeIf { it.isNotEmpty() }?.let { IdsFilterDto(none = it) },
            takenAt = dateFilterOf(query.dateFilter, now),
            rating = query.minRating?.let { NumberFilterDto(gte = it) },
            or = branches.takeIf { it.isNotEmpty() },
        )
    }

    private fun dateFilterOf(filter: DateFilter, now: ZonedDateTime): DateFilterDto? {
        val zone = now.zone
        fun startOf(day: LocalDate) = day.atStartOfDay(zone).toInstant().toString()
        fun endOf(day: LocalDate) = day.atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()
            .let { java.time.Instant.ofEpochMilli(it).toString() }
        return when (filter) {
            DateFilter.None -> null
            is DateFilter.LastDays -> DateFilterDto(gte = startOf(now.toLocalDate().minusDays(filter.days.toLong())))
            is DateFilter.Between -> if (filter.from == null && filter.to == null) {
                null
            } else {
                DateFilterDto(gte = filter.from?.let(::startOf), lte = filter.to?.let(::endOf))
            }
        }
    }
}
