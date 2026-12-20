package dev.maharshpatel.pframe.immich

import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AlbumSummary
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PersonSummary
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.SearchPage
import dev.maharshpatel.pframe.core.model.SemVer
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.net.ErrorMapping
import dev.maharshpatel.pframe.core.net.ImmichClients
import dev.maharshpatel.pframe.core.net.ServerUrls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.create
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * The real [ImmichRepository] (F02 sections 2 to 6), on Retrofit over `immichHttp`.
 *
 * - Never throws (except cancellation) and never retries; every failure is mapped by
 *   [ErrorMapping] and also published in [lastCallFailure].
 * - Albums and people are cached for [LIST_CACHE_TTL] per server; `forceReload` skips it.
 * - [detail] results are kept in an LRU of [DETAIL_CACHE_SIZE].
 *
 * @param baseHttp base client; Test connection builds its one-off clients from it.
 * @param immichHttp client with the auth interceptor, for every saved-settings call.
 * @param settings current settings (server URL).
 * @param clock time source for caches, dates and the memories day.
 * @param dispatchers network runs on `io`.
 */
class RetrofitImmichRepository(
    private val baseHttp: OkHttpClient,
    private val immichHttp: OkHttpClient,
    private val settings: StateFlow<Settings>,
    private val clock: AppClock,
    private val dispatchers: DispatcherProvider,
) : ImmichRepository {

    private val lastFailure = MutableStateFlow<Failure?>(null)
    override val lastCallFailure: StateFlow<Failure?> = lastFailure.asStateFlow()

    @Volatile
    private var savedApi: Pair<String, ImmichApi>? = null

    private val albumsMutex = Mutex()
    private var albumsCache: Cached<List<AlbumSummary>>? = null
    private val peopleMutex = Mutex()
    private var peopleCache: Cached<List<PersonSummary>>? = null
    private val details = object : LinkedHashMap<String, PhotoDetail>(DETAIL_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PhotoDetail>?): Boolean =
            size > DETAIL_CACHE_SIZE
    }

    // ---- Test connection (section 5) ----

    override suspend fun testConnection(url: String, headers: List<HeaderPair>, apiKey: String): Outcome<ServerInfo> {
        val normalized = ServerUrls.normalize(url) ?: return Outcome.Err(Failure.BadResponse("invalid server URL"))
        if (!normalized.startsWith("https://")) return Outcome.Err(Failure.BadResponse("https required"))
        val server = Settings.Server(url = normalized, headers = headers, apiKey = apiKey)
        val base = "$normalized/api"
        val headersOnly = buildApi(base, ImmichClients.testClient(baseHttp, server, sendApiKey = false))
        val withKey = buildApi(base, ImmichClients.testClient(baseHttp, server, sendApiKey = true))

        val ping = call(PingDto.serializer()) { headersOnly.ping() }
        if (ping is Outcome.Err) return ping
        if ((ping as Outcome.Ok).value.res != "pong") return Outcome.Err(Failure.BadResponse("not an Immich server"))

        val versionDto = when (val v = call(ServerVersionDto.serializer()) { headersOnly.version() }) {
            is Outcome.Err -> return v
            is Outcome.Ok -> v.value
        }
        val version = SemVer(versionDto.major, versionDto.minor, versionDto.patch)
        if (version < SemVer.MIN_IMMICH) return Outcome.Err(Failure.ServerTooOld(version, SemVer.MIN_IMMICH))

        val user = when (val u = call(UserDto.serializer()) { withKey.myUser() }) {
            is Outcome.Err -> return u
            is Outcome.Ok -> u.value
        }

        val missing = when (val k = call(ApiKeyDto.serializer()) { withKey.myApiKey() }) {
            is Outcome.Ok -> missingPermissions(k.value.permissions)
            is Outcome.Err -> {
                Log.w(TAG, "could not read key permissions: ${k.failure.javaClass.simpleName}")
                emptyList()
            }
        }
        Log.i(TAG, "test connection passed, Immich $version")
        return Outcome.Ok(ServerInfo(version, user.name, user.email, missing))
    }

    // ---- Lists (section 6) ----

    override suspend fun albums(forceReload: Boolean): Outcome<List<AlbumSummary>> = albumsMutex.withLock {
        val server = settings.value.server
        albumsCache?.takeIf { !forceReload && it.isFresh(server) }?.let { return@withLock Outcome.Ok(it.value) }
        val result = withSavedApi { api ->
            val owned = when (val o = call(ListSerializer(AlbumDto.serializer())) { api.albums() }) {
                is Outcome.Err -> return@withSavedApi o
                is Outcome.Ok -> o.value
            }
            val shared = when (val s = call(ListSerializer(AlbumDto.serializer())) { api.albums(isShared = true) }) {
                is Outcome.Err -> return@withSavedApi s
                is Outcome.Ok -> s.value
            }
            Outcome.Ok(
                (owned + shared).distinctBy { it.id }.map {
                    AlbumSummary(it.id, it.albumName, it.assetCount, it.albumThumbnailAssetId, it.shared)
                },
            )
        }
        track(result)
        if (result is Outcome.Ok) albumsCache = Cached(server, clock.now().toInstant(), result.value)
        result
    }

    override suspend fun people(forceReload: Boolean): Outcome<List<PersonSummary>> = peopleMutex.withLock {
        val server = settings.value.server
        peopleCache?.takeIf { !forceReload && it.isFresh(server) }?.let { return@withLock Outcome.Ok(it.value) }
        val result = withSavedApi { api ->
            val people = mutableListOf<PersonSummary>()
            var page = 1
            while (page <= MAX_PEOPLE_PAGES) {
                val dto = when (val p = call(PeopleDto.serializer()) { api.people(page, PEOPLE_PAGE_SIZE) }) {
                    is Outcome.Err -> return@withSavedApi p
                    is Outcome.Ok -> p.value
                }
                dto.people.filter { !it.isHidden && it.name.isNotBlank() }
                    .mapTo(people) { PersonSummary(it.id, it.name.trim()) }
                if (dto.hasNextPage != true || dto.people.isEmpty()) break
                page++
            }
            Outcome.Ok(people.distinctBy { it.id })
        }
        track(result)
        if (result is Outcome.Ok) peopleCache = Cached(server, clock.now().toInstant(), result.value)
        result
    }

    // ---- Search (section 3) ----

    override suspend fun searchPage(query: PoolQuery, cursor: String?, pageSize: Int): Outcome<SearchPage> {
        val body = MetadataSearchDto(
            filter = SearchQueries.filterOf(query, clock.now()),
            size = pageSize.coerceIn(1, SearchPage.MAX_PAGE_SIZE),
            cursor = cursor?.takeIf { it.isNotEmpty() },
        )
        val result = withSavedApi { api ->
            when (val r = call(SearchResponseDto.serializer()) { api.searchMetadata(body) }) {
                is Outcome.Err -> r
                is Outcome.Ok -> Outcome.Ok(
                    SearchPage(
                        items = r.value.assets.items.filter { it.isImage() }.map { it.toPhotoRef(isMemory = false) },
                        nextCursor = r.value.assets.nextCursor?.takeIf { it.isNotEmpty() },
                        // `assets.total` counts only this page in 3.4.2 (DECISIONS), so it is not reported.
                        total = null,
                    ),
                )
            }
        }
        return track(result)
    }

    override suspend fun countMatches(query: PoolQuery): Outcome<Int> {
        val filter = SearchQueries.filterOf(query, clock.now())
        val stats = withSavedApi { api ->
            call(StatisticsDto.serializer()) { api.searchStatistics(StatisticsSearchDto(filter)) }
        }
        val result = when {
            stats is Outcome.Ok -> Outcome.Ok(stats.value.total)
            stats is Outcome.Err && stats.failure is Failure.MissingPermission -> {
                Log.w(TAG, "key lacks asset.statistics; counting by paging")
                countByPaging(query)
            }
            else -> stats as Outcome.Err
        }
        return track(result)
    }

    private suspend fun countByPaging(query: PoolQuery): Outcome<Int> {
        var count = 0
        var cursor: String? = null
        do {
            when (val page = searchPage(query, cursor, SearchPage.MAX_PAGE_SIZE)) {
                is Outcome.Err -> return page
                is Outcome.Ok -> {
                    count += page.value.items.size
                    cursor = page.value.nextCursor
                }
            }
        } while (cursor != null)
        return Outcome.Ok(count)
    }

    override suspend fun memoriesFor(date: LocalDate): Outcome<List<PhotoRef>> {
        val result = withSavedApi { api ->
            when (val r = call(ListSerializer(MemoryDto.serializer())) { api.memories(date.format(DateTimeFormatter.ISO_LOCAL_DATE)) }) {
                is Outcome.Err -> r
                is Outcome.Ok -> Outcome.Ok(
                    r.value.filter { it.type == null || it.type == ImmichApi.MEMORY_ON_THIS_DAY }
                        .flatMap { it.assets }
                        .filter { it.type == SearchQueries.IMAGE }
                        .distinctBy { it.id }
                        .map { it.toPhotoRef(isMemory = true) },
                )
            }
        }
        return track(result)
    }

    // ---- Detail ----

    override suspend fun detail(id: String): Outcome<PhotoDetail> {
        synchronized(details) { details[id] }?.let { return track(Outcome.Ok(it)) }
        val result = withSavedApi { api ->
            when (val r = call(AssetDto.serializer()) { api.asset(id) }) {
                is Outcome.Err -> r
                is Outcome.Ok -> Outcome.Ok(r.value.toDetail())
            }
        }
        if (result is Outcome.Ok) synchronized(details) { details[id] = result.value }
        return track(result)
    }

    // ---- URL builders ----

    override fun previewUrl(id: String): String = assetImageUrl(id, "preview")

    override fun thumbnailUrl(id: String): String = assetImageUrl(id, "thumbnail")

    override fun personFaceUrl(id: String): String =
        apiBaseOrEmpty() + ImmichApi.PATH_PERSON_THUMBNAIL.replace("{id}", encode(id))

    private fun assetImageUrl(id: String, size: String): String =
        apiBaseOrEmpty() + ImmichApi.PATH_ASSET_THUMBNAIL.replace("{id}", encode(id)) + "?size=$size"

    private fun apiBaseOrEmpty(): String = ServerUrls.apiBase(settings.value.server.url) ?: ""

    private fun encode(id: String): String = URLEncoder.encode(id, "UTF-8").replace("+", "%20")

    // ---- Plumbing ----

    private fun <T> track(outcome: Outcome<T>): Outcome<T> {
        lastFailure.value = (outcome as? Outcome.Err)?.failure
        return outcome
    }

    private suspend fun <T> withSavedApi(block: suspend (ImmichApi) -> Outcome<T>): Outcome<T> {
        val base = ServerUrls.apiBase(settings.value.server.url)
            ?: return Outcome.Err(Failure.BadResponse("server URL not set"))
        if (!base.startsWith("https://")) return Outcome.Err(Failure.BadResponse("https required"))
        val api = savedApi?.takeIf { it.first == base }?.second
            ?: buildApi(base, immichHttp).also { savedApi = base to it }
        return block(api)
    }

    private fun buildApi(apiBase: String, client: OkHttpClient): ImmichApi =
        Retrofit.Builder()
            .baseUrl("$apiBase/")
            .client(client)
            .addConverterFactory(JSON.asConverterFactory(JSON_MEDIA_TYPE))
            .build()
            .create()

    /**
     * Runs one request on `io` and maps it: exceptions and non-usable answers through
     * [ErrorMapping], then parses a usable body with [strategy].
     */
    private suspend fun <T> call(
        strategy: DeserializationStrategy<T>,
        request: suspend () -> Response<ResponseBody>,
    ): Outcome<T> = withContext(dispatchers.io) {
        try {
            val response = request()
            val raw = response.raw()
            val path = ServerUrls.apiPath(raw.request.url.encodedPath)
            val contentType = raw.header("Content-Type")
            val text = (if (response.isSuccessful) response.body() else response.errorBody())?.use { it.string() }
            val failure = ErrorMapping.mapError(response.code(), contentType, text, path)
            if (failure != null) {
                Log.w(TAG, "$path -> ${response.code()}: ${failure.javaClass.simpleName}")
                Outcome.Err(failure)
            } else {
                Outcome.Ok(JSON.decodeFromString(strategy, text ?: ""))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = ErrorMapping.mapError(e)
            Log.w(TAG, "call failed: ${failure.javaClass.simpleName} (${e.javaClass.simpleName})")
            Outcome.Err(failure)
        }
    }

    private fun missingPermissions(reported: List<String>): List<String> =
        if (PERMISSION_ALL in reported) emptyList() else NEEDED_PERMISSIONS.filterNot { it in reported }

    private fun AssetDto.isImage(): Boolean = type == null || type == SearchQueries.IMAGE

    private fun AssetDto.toPhotoRef(isMemory: Boolean) = PhotoRef(
        id = id,
        width = width ?: 0,
        height = height ?: 0,
        takenAt = parseLocalDateTime(localDateTime),
        isMemory = isMemory,
    )

    private fun AssetDto.toDetail(): PhotoDetail {
        val exif = exifInfo
        val taken = parseLocalDateTime(localDateTime) ?: exif?.dateTimeOriginal?.let { text ->
            try {
                OffsetDateTime.parse(text).atZoneSameInstant(clock.now().zone).toLocalDateTime()
            } catch (e: DateTimeParseException) {
                null
            }
        }
        return PhotoDetail(
            id = id,
            takenAt = taken,
            city = exif?.city?.takeIf { it.isNotBlank() },
            state = exif?.state?.takeIf { it.isNotBlank() },
            country = exif?.country?.takeIf { it.isNotBlank() },
            description = exif?.description?.takeIf { it.isNotBlank() },
            people = people.orEmpty().map { it.name.trim() }.filter { it.isNotEmpty() },
            orientation = exif?.orientation?.trim()?.toIntOrNull()?.takeIf { it in 1..8 },
            hasHiddenPerson = people.orEmpty().any { it.isHidden },
        )
    }

    private class Cached<T>(val server: Settings.Server, val at: Instant, val value: T)

    private fun Cached<*>.isFresh(current: Settings.Server): Boolean =
        server == current && Duration.between(at, clock.now().toInstant()) < LIST_CACHE_TTL

    /** Constants. */
    companion object {
        private const val TAG = "Immich"

        /** Album and people list cache lifetime (section 6). */
        val LIST_CACHE_TTL: Duration = Duration.ofMinutes(5)

        /** Size of the [detail] LRU (section 6). */
        const val DETAIL_CACHE_SIZE = 30

        /** `GET /people` page size (spec maximum). */
        const val PEOPLE_PAGE_SIZE = 1000
        private const val MAX_PEOPLE_PAGES = 100

        /** Permission that stands for every permission. */
        const val PERMISSION_ALL = "all"

        /**
         * Key permissions PFrame needs (section 2), plus `asset.statistics` for the fast match
         * count (DECISIONS 2026-12-20). Test connection warns about any not reported.
         */
        val NEEDED_PERMISSIONS = listOf(
            "user.read", "album.read", "person.read", "asset.read", "asset.view", "memory.read", "asset.statistics",
        )

        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        /** Wire JSON: unknown fields ignored, nulls omitted, defaults sent. */
        internal val JSON = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
            coerceInputValues = true
        }

        /**
         * Immich's `localDateTime` is the local wall time written with a `Z` suffix; the offset
         * is dropped, not applied.
         */
        internal fun parseLocalDateTime(text: String?): LocalDateTime? {
            if (text.isNullOrBlank()) return null
            return try {
                OffsetDateTime.parse(text).toLocalDateTime()
            } catch (e: DateTimeParseException) {
                try {
                    LocalDateTime.parse(text)
                } catch (e2: DateTimeParseException) {
                    null
                }
            }
        }
    }
}
