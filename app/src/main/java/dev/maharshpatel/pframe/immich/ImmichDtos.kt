package dev.maharshpatel.pframe.immich

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire types of the Immich v3.4.2 API (F02 section 2). Only fields PFrame reads or sends.
// Every @SerialName must exist in the named OpenAPI schema (ImmichContractTest checks it).

/** `ServerPingResponse`. */
@Serializable
internal data class PingDto(@SerialName("res") val res: String? = null)

/** `ServerVersionResponseDto`. */
@Serializable
internal data class ServerVersionDto(
    @SerialName("major") val major: Int,
    @SerialName("minor") val minor: Int,
    @SerialName("patch") val patch: Int,
)

/** `UserAdminResponseDto`. */
@Serializable
internal data class UserDto(
    @SerialName("name") val name: String = "",
    @SerialName("email") val email: String = "",
)

/** `ApiKeyResponseDto`. */
@Serializable
internal data class ApiKeyDto(@SerialName("permissions") val permissions: List<String> = emptyList())

/** `AlbumResponseDto`. */
@Serializable
internal data class AlbumDto(
    @SerialName("id") val id: String,
    @SerialName("albumName") val albumName: String = "",
    @SerialName("assetCount") val assetCount: Int = 0,
    @SerialName("albumThumbnailAssetId") val albumThumbnailAssetId: String? = null,
    @SerialName("shared") val shared: Boolean = false,
)

/** `PeopleResponseDto`. */
@Serializable
internal data class PeopleDto(
    @SerialName("people") val people: List<PersonDto> = emptyList(),
    @SerialName("hasNextPage") val hasNextPage: Boolean? = null,
)

/** `PersonResponseDto`. */
@Serializable
internal data class PersonDto(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String = "",
    @SerialName("isHidden") val isHidden: Boolean = false,
)

/** `AssetResponseDto`. */
@Serializable
internal data class AssetDto(
    @SerialName("id") val id: String,
    @SerialName("type") val type: String? = null,
    @SerialName("width") val width: Int? = null,
    @SerialName("height") val height: Int? = null,
    @SerialName("localDateTime") val localDateTime: String? = null,
    @SerialName("exifInfo") val exifInfo: ExifDto? = null,
    @SerialName("people") val people: List<PersonDto>? = null,
)

/** `ExifResponseDto`. `orientation` is a string in 3.4.2. */
@Serializable
internal data class ExifDto(
    @SerialName("dateTimeOriginal") val dateTimeOriginal: String? = null,
    @SerialName("city") val city: String? = null,
    @SerialName("state") val state: String? = null,
    @SerialName("country") val country: String? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("orientation") val orientation: String? = null,
)

/** `MemoryResponseDto`. */
@Serializable
internal data class MemoryDto(
    @SerialName("type") val type: String? = null,
    @SerialName("assets") val assets: List<AssetDto> = emptyList(),
)

/** `SearchResponseDto`. */
@Serializable
internal data class SearchResponseDto(@SerialName("assets") val assets: SearchAssetsDto)

/** `SearchAssetResponseDto`. `total` is deprecated and counts only this page (F02 section 3). */
@Serializable
internal data class SearchAssetsDto(
    @SerialName("items") val items: List<AssetDto> = emptyList(),
    @SerialName("nextCursor") val nextCursor: String? = null,
)

/** `SearchStatisticsResponseDto`. */
@Serializable
internal data class StatisticsDto(@SerialName("total") val total: Int)

/** `MetadataSearchDto`: only the new-shape fields (F02 section 3). */
@Serializable
internal data class MetadataSearchDto(
    @SerialName("filter") val filter: SearchFilterDto,
    @SerialName("size") val size: Int,
    @SerialName("cursor") val cursor: String? = null,
    @SerialName("withExif") val withExif: Boolean = false,
    @SerialName("withPeople") val withPeople: Boolean = false,
    @SerialName("orderBy") val orderBy: SearchOrderDto = SearchOrderDto(),
)

/** `StatisticsSearchDto`: only `filter`. */
@Serializable
internal data class StatisticsSearchDto(@SerialName("filter") val filter: SearchFilterDto)

/** `SearchOrder`. Newest first by capture time, so cursor paging is stable. */
@Serializable
internal data class SearchOrderDto(
    @SerialName("field") val field: String = "fileCreatedAt",
    @SerialName("direction") val direction: String = "desc",
)

/** `SearchFilter`: top-level conditions are ANDed; [or] branches are ORed, then ANDed. */
@Serializable
internal data class SearchFilterDto(
    @SerialName("type") val type: EnumFilterDto? = null,
    @SerialName("visibility") val visibility: EnumFilterDto? = null,
    @SerialName("albumIds") val albumIds: IdsFilterDto? = null,
    @SerialName("personIds") val personIds: IdsFilterDto? = null,
    @SerialName("takenAt") val takenAt: DateFilterDto? = null,
    @SerialName("rating") val rating: NumberFilterDto? = null,
    @SerialName("or") val or: List<SearchFilterBranchDto>? = null,
)

/** `SearchFilterBranch`: one chosen source. */
@Serializable
internal data class SearchFilterBranchDto(
    @SerialName("albumIds") val albumIds: IdsFilterDto? = null,
    @SerialName("personIds") val personIds: IdsFilterDto? = null,
    @SerialName("isFavorite") val isFavorite: BoolFilterDto? = null,
)

/** `IdsFilter`. */
@Serializable
internal data class IdsFilterDto(
    @SerialName("any") val any: List<String>? = null,
    @SerialName("none") val none: List<String>? = null,
)

/** `BoolFilter`. */
@Serializable
internal data class BoolFilterDto(@SerialName("eq") val eq: Boolean)

/** `EnumFilterAssetType` and `EnumFilterAssetVisibility`. */
@Serializable
internal data class EnumFilterDto(
    @SerialName("eq") val eq: String? = null,
    @SerialName("in") val anyOf: List<String>? = null,
)

/** `DateFilter`: ISO date-times, either end optional. */
@Serializable
internal data class DateFilterDto(
    @SerialName("gte") val gte: String? = null,
    @SerialName("lte") val lte: String? = null,
)

/** `NumberFilterNullable`. */
@Serializable
internal data class NumberFilterDto(@SerialName("gte") val gte: Int)
