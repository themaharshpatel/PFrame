package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.AlbumSummary
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PersonSummary
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.SearchPage
import dev.maharshpatel.pframe.core.model.ServerInfo
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/**
 * Every read-only call PFrame makes to Immich (implemented by F02 in `immich`). Uses the saved
 * server settings, except [testConnection]. Never throws; never retries (callers own backoff).
 */
interface ImmichRepository {

    /**
     * Failure of the most recent call made through this repository, or null after a call
     * succeeded. F03 derives offline mode from it (connectivity failures only).
     */
    val lastCallFailure: StateFlow<Failure?>

    /**
     * Runs the Test connection steps (F02 section 5) with the given, possibly unsaved values.
     *
     * @param url server URL as typed; normalised first.
     * @param headers custom headers to send.
     * @param apiKey API key to test.
     */
    suspend fun testConnection(url: String, headers: List<HeaderPair>, apiKey: String): Outcome<ServerInfo>

    /** Owned and shared albums, merged by id. Cached 5 minutes unless [forceReload]. */
    suspend fun albums(forceReload: Boolean = false): Outcome<List<AlbumSummary>>

    /** Named, visible people. Cached 5 minutes unless [forceReload]. */
    suspend fun people(forceReload: Boolean = false): Outcome<List<PersonSummary>>

    /**
     * One page of photos matching [query].
     *
     * @param cursor cursor from the previous page's [SearchPage.nextCursor], null for the first.
     * @param pageSize page size, 1..[SearchPage.MAX_PAGE_SIZE].
     */
    suspend fun searchPage(
        query: PoolQuery,
        cursor: String?,
        pageSize: Int = SearchPage.MAX_PAGE_SIZE,
    ): Outcome<SearchPage>

    /** Number of photos matching [query] (SRC-12). */
    suspend fun countMatches(query: PoolQuery): Outcome<Int>

    /** "On this day" photos for [date], images only, with [PhotoRef.isMemory] true (SRC-13). */
    suspend fun memoriesFor(date: LocalDate): Outcome<List<PhotoRef>>

    /** Details of one photo for the info overlay. */
    suspend fun detail(id: String): Outcome<PhotoDetail>

    /** Absolute URL of the display-size (`preview`) image of [id]. */
    fun previewUrl(id: String): String

    /** Absolute URL of the small (`thumbnail`) image of [id], for pickers. */
    fun thumbnailUrl(id: String): String

    /** Absolute URL of the face thumbnail of person [id]. */
    fun personFaceUrl(id: String): String
}
