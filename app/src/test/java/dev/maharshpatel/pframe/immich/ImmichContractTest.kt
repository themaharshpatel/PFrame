package dev.maharshpatel.pframe.immich

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * F02 section 2 and 7: every DTO field, path, query parameter and permission PFrame uses
 * exists in the Immich v3.4.2 OpenAPI file (`src/test/resources/immich-openapi-3.4.2.json`).
 */
class ImmichContractTest {

    private val spec: JsonObject = Json.parseToJsonElement(
        ImmichContractTest::class.java.getResource("/immich-openapi-3.4.2.json")!!.readText(),
    ).jsonObject
    private val schemas = spec["components"]!!.jsonObject["schemas"]!!.jsonObject
    private val paths = spec["paths"]!!.jsonObject

    /** Each DTO and the OpenAPI schema it mirrors. */
    private val dtoSchemas: List<Pair<KSerializer<*>, String>> = listOf(
        PingDto.serializer() to "ServerPingResponse",
        ServerVersionDto.serializer() to "ServerVersionResponseDto",
        UserDto.serializer() to "UserAdminResponseDto",
        ApiKeyDto.serializer() to "ApiKeyResponseDto",
        AlbumDto.serializer() to "AlbumResponseDto",
        PeopleDto.serializer() to "PeopleResponseDto",
        PersonDto.serializer() to "PersonResponseDto",
        AssetDto.serializer() to "AssetResponseDto",
        ExifDto.serializer() to "ExifResponseDto",
        MemoryDto.serializer() to "MemoryResponseDto",
        SearchResponseDto.serializer() to "SearchResponseDto",
        SearchAssetsDto.serializer() to "SearchAssetResponseDto",
        StatisticsDto.serializer() to "SearchStatisticsResponseDto",
        MetadataSearchDto.serializer() to "MetadataSearchDto",
        StatisticsSearchDto.serializer() to "StatisticsSearchDto",
        SearchOrderDto.serializer() to "SearchOrder",
        SearchFilterDto.serializer() to "SearchFilter",
        SearchFilterBranchDto.serializer() to "SearchFilterBranch",
        IdsFilterDto.serializer() to "IdsFilter",
        BoolFilterDto.serializer() to "BoolFilter",
        EnumFilterDto.serializer() to "EnumFilterAssetType",
        EnumFilterDto.serializer() to "EnumFilterAssetVisibility",
        DateFilterDto.serializer() to "DateFilter",
        NumberFilterDto.serializer() to "NumberFilterNullable",
    )

    @Test
    fun `spec file is Immich 3_4_2`() {
        assertEquals("3.4.2", spec["info"]!!.jsonObject["version"]!!.jsonPrimitive.content)
    }

    @Test
    fun `every SerialName exists in its schema`() {
        for ((serializer, schemaName) in dtoSchemas) {
            val properties = schemas[schemaName]?.jsonObject?.get("properties")?.jsonObject
            assertNotNull("schema $schemaName missing", properties)
            for (name in serializer.descriptor.elementNames) {
                assertTrue("$schemaName has no field '$name'", name in properties!!)
            }
        }
    }

    @Test
    fun `every DTO class is checked`() {
        val checked = dtoSchemas.map { it.first.descriptor.serialName }.toSet()
        val all = listOf<SerialDescriptor>(
            PingDto.serializer().descriptor, ServerVersionDto.serializer().descriptor, UserDto.serializer().descriptor,
            ApiKeyDto.serializer().descriptor, AlbumDto.serializer().descriptor, PeopleDto.serializer().descriptor,
            PersonDto.serializer().descriptor, AssetDto.serializer().descriptor, ExifDto.serializer().descriptor,
            MemoryDto.serializer().descriptor, SearchResponseDto.serializer().descriptor,
            SearchAssetsDto.serializer().descriptor, StatisticsDto.serializer().descriptor,
            MetadataSearchDto.serializer().descriptor, StatisticsSearchDto.serializer().descriptor,
            SearchOrderDto.serializer().descriptor, SearchFilterDto.serializer().descriptor,
            SearchFilterBranchDto.serializer().descriptor, IdsFilterDto.serializer().descriptor,
            BoolFilterDto.serializer().descriptor, EnumFilterDto.serializer().descriptor,
            DateFilterDto.serializer().descriptor, NumberFilterDto.serializer().descriptor,
        )
        assertEquals(all.map { it.serialName }.toSet(), checked)
    }

    @Test
    fun `every Retrofit path, method and query parameter exists`() {
        for (method in ImmichApi::class.java.declaredMethods) {
            val get = method.getAnnotation(GET::class.java)?.value
            val post = method.getAnnotation(POST::class.java)?.value
            val (verb, relative) = when {
                get != null -> "get" to get
                post != null -> "post" to post
                else -> continue
            }
            val path = "/$relative"
            val operation = paths[path]?.jsonObject?.get(verb)?.jsonObject
            assertNotNull("$verb $path not in the spec", operation)
            val specParams = (operation!!["parameters"] as? JsonArray).orEmpty()
                .map { it.jsonObject["name"]!!.jsonPrimitive.content }
            val queries = method.parameterAnnotations.flatMap { it.toList() }.filterIsInstance<Query>().map { it.value }
            for (query in queries) assertTrue("$path has no query '$query'", query in specParams)
        }
    }

    @Test
    fun `image URL paths exist`() {
        val thumb = paths[ImmichApi.PATH_ASSET_THUMBNAIL]!!.jsonObject["get"]!!.jsonObject
        assertEquals("viewAsset", thumb["operationId"]!!.jsonPrimitive.content)
        val sizes = schemas["AssetMediaSize"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue("preview" in sizes && "thumbnail" in sizes)
        val face = paths[ImmichApi.PATH_PERSON_THUMBNAIL]!!.jsonObject["get"]!!.jsonObject
        assertEquals("getPersonThumbnail", face["operationId"]!!.jsonPrimitive.content)
    }

    @Test
    fun `enum values sent exist`() {
        fun enumOf(name: String) = schemas[name]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue(SearchQueries.IMAGE in enumOf("AssetTypeEnum"))
        assertTrue(enumOf("AssetVisibility").containsAll(listOf("timeline", "archive")))
        assertTrue(ImmichApi.MEMORY_ON_THIS_DAY in enumOf("MemoryType"))
        assertTrue(SearchOrderDto().field in enumOf("SearchOrderField"))
        assertTrue(SearchOrderDto().direction in enumOf("AssetOrder"))
    }

    @Test
    fun `needed permissions exist`() {
        val permissions = schemas["Permission"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue(RetrofitImmichRepository.PERMISSION_ALL in permissions)
        for (p in RetrofitImmichRepository.NEEDED_PERMISSIONS) assertTrue("unknown permission $p", p in permissions)
    }

    @Test
    fun `auth header is the api_key scheme`() {
        val scheme = spec["components"]!!.jsonObject["securitySchemes"]!!.jsonObject["api_key"]!!.jsonObject
        assertEquals("x-api-key", scheme["name"]!!.jsonPrimitive.content)
        assertEquals("header", scheme["in"]!!.jsonPrimitive.content)
    }
}
