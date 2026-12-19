package dev.maharshpatel.pframe.immich

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The read-only Immich v3.4.2 endpoints PFrame uses (F02 section 2), relative to
 * `<server>/api/`. Bodies are returned raw so the repository can check status and
 * `Content-Type` before parsing (CON-6). `ImmichContractTest` checks every path against the
 * OpenAPI file.
 *
 * Image endpoints (`/assets/{id}/thumbnail`, `/people/{id}/thumbnail`) are not here: Coil
 * loads them from the URLs the repository builds.
 */
internal interface ImmichApi {

    /** `pingServer`. */
    @GET("server/ping")
    suspend fun ping(): Response<ResponseBody>

    /** `getServerVersion`. */
    @GET("server/version")
    suspend fun version(): Response<ResponseBody>

    /** `getMyUser`. */
    @GET("users/me")
    suspend fun myUser(): Response<ResponseBody>

    /** `getMyApiKey`. */
    @GET("api-keys/me")
    suspend fun myApiKey(): Response<ResponseBody>

    /** `getAllAlbums`; [isShared] null for owned albums, true for shared ones. */
    @GET("albums")
    suspend fun albums(@Query("isShared") isShared: Boolean? = null): Response<ResponseBody>

    /** `getAllPeople`. */
    @GET("people")
    suspend fun people(
        @Query("page") page: Int,
        @Query("size") size: Int,
        @Query("withHidden") withHidden: Boolean = false,
    ): Response<ResponseBody>

    /** `searchAssets`. */
    @POST("search/metadata")
    suspend fun searchMetadata(@Body body: MetadataSearchDto): Response<ResponseBody>

    /** `searchAssetStatistics` (match count; DECISIONS 2026-12-20). */
    @POST("search/statistics")
    suspend fun searchStatistics(@Body body: StatisticsSearchDto): Response<ResponseBody>

    /** `searchMemories`. */
    @GET("memories")
    suspend fun memories(
        @Query("for") date: String,
        @Query("type") type: String = MEMORY_ON_THIS_DAY,
    ): Response<ResponseBody>

    /** `getAssetInfo`. */
    @GET("assets/{id}")
    suspend fun asset(@Path("id") id: String): Response<ResponseBody>

    /** Constants. */
    companion object {
        /** `MemoryType.on_this_day`. */
        const val MEMORY_ON_THIS_DAY = "on_this_day"

        /** Image paths built as URLs for Coil, relative to `/api`. */
        const val PATH_ASSET_THUMBNAIL = "/assets/{id}/thumbnail"

        /** Person face path, relative to `/api`. */
        const val PATH_PERSON_THUMBNAIL = "/people/{id}/thumbnail"
    }
}
