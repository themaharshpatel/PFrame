package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.ImmichRepository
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * In-memory [ImmichRepository] serving [SampleData]. Every query matches all [photos]
 * (filters are not applied). Set [failWith] to make every call fail.
 *
 * @param photos photos served by searches; memories are those with `isMemory`.
 * @param baseUrl base of the URLs built by [previewUrl] and friends.
 */
class FakeImmichRepository(
    var photos: List<PhotoRef> = SampleData.photos,
    private val baseUrl: String = SampleData.SERVER_URL,
) : ImmichRepository {

    /** When set, every suspend call returns `Err(failWith)`. */
    var failWith: Failure? = null

    /** Queries passed to [searchPage] and [countMatches], for tests. */
    val queries = mutableListOf<PoolQuery>()

    private val lastFailure = MutableStateFlow<Failure?>(null)

    /** Failure of the last call, null after a success. */
    override val lastCallFailure: StateFlow<Failure?> = lastFailure.asStateFlow()

    private fun <T> answer(value: () -> T): Outcome<T> {
        val failure = failWith
        lastFailure.value = failure
        return if (failure != null) Outcome.Err(failure) else Outcome.Ok(value())
    }

    /** Passes with [SampleData.serverInfo]. */
    override suspend fun testConnection(url: String, headers: List<HeaderPair>, apiKey: String): Outcome<ServerInfo> =
        answer { SampleData.serverInfo }

    /** [SampleData.albums]. */
    override suspend fun albums(forceReload: Boolean): Outcome<List<AlbumSummary>> =
        answer { SampleData.albums }

    /** [SampleData.people]. */
    override suspend fun people(forceReload: Boolean): Outcome<List<PersonSummary>> =
        answer { SampleData.people }

    /** Pages over the non-memory [photos]; the cursor is the start index. */
    override suspend fun searchPage(query: PoolQuery, cursor: String?, pageSize: Int): Outcome<SearchPage> = answer {
        queries += query
        val all = photos.filterNot { it.isMemory }
        val start = cursor?.toIntOrNull() ?: 0
        val end = minOf(all.size, start + pageSize.coerceAtLeast(1))
        SearchPage(all.subList(start, end), if (end < all.size) end.toString() else null, all.size)
    }

    /** Number of non-memory [photos]. */
    override suspend fun countMatches(query: PoolQuery): Outcome<Int> = answer {
        queries += query
        photos.count { !it.isMemory }
    }

    /** The memory [photos], whatever the date. */
    override suspend fun memoriesFor(date: LocalDate): Outcome<List<PhotoRef>> =
        answer { photos.filter { it.isMemory } }

    /** From [SampleData.details], or `NotFound`. */
    override suspend fun detail(id: String): Outcome<PhotoDetail> {
        if (failWith == null && id !in SampleData.details) {
            lastFailure.value = Failure.NotFound
            return Outcome.Err(Failure.NotFound)
        }
        return answer { SampleData.details.getValue(id) }
    }

    /** `<baseUrl>/api/assets/<id>/thumbnail?size=preview`. */
    override fun previewUrl(id: String): String = "$baseUrl/api/assets/$id/thumbnail?size=preview"

    /** `<baseUrl>/api/assets/<id>/thumbnail?size=thumbnail`. */
    override fun thumbnailUrl(id: String): String = "$baseUrl/api/assets/$id/thumbnail?size=thumbnail"

    /** `<baseUrl>/api/people/<id>/thumbnail`. */
    override fun personFaceUrl(id: String): String = "$baseUrl/api/people/$id/thumbnail"
}
