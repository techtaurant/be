package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.time.Instant
import java.time.temporal.ChronoUnit

@DisplayName("조직 검색 목록 통합 테스트")
class SearchOrganizationIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var organizationFollowRepository: OrganizationFollowRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @Test
    @DisplayName("소개에만 검색어가 있는 조직도 나오고, 소개는 검색어 둘레만 자르며 검색어가 없으면 그대로, 소개가 없으면 null이다")
    fun getSearchOrganizations_differentDescriptions_returnsExcerptOfDescription() {
        // Given
        saveOrganization(name = "운영 모임", description = "가".repeat(50) + " 쿼리 튜닝을 함께 해요", daysAfter = 3)
        saveOrganization(name = "쿼리 연구회", description = "**EXPLAIN**으로 `실행 계획`을 읽어요", daysAfter = 2)
        saveOrganization(name = "쿼리 모임", description = null, daysAfter = 1)

        // When
        val response = searchOrganizations("keyword" to "쿼리")

        // Then
        response
            .body("data.content.name", contains("쿼리 연구회", "쿼리 모임", "운영 모임"))
            .body(
                "data.content.excerpt",
                contains(
                    mapOf("text" to "**EXPLAIN**으로 `실행 계획`을 읽어요", "isCutAtStart" to false, "isCutAtEnd" to false),
                    null,
                    mapOf("text" to "가".repeat(39) + " 쿼리 튜닝을 함께 해요", "isCutAtStart" to true, "isCutAtEnd" to false),
                ),
            )
    }

    @Test
    @DisplayName("멤버 2명, 팔로워 3명이고 로고가 없는 조직은 두 수와 null 로고를 정해진 필드에만 담아 준다")
    fun getSearchOrganizations_membersAndFollowersWithoutLogo_returnsOnlyContractFields() {
        // Given
        val organization = saveOrganization(name = "운영 DB 길드", description = "운영 중인 DB를 함께 돌보는 모임")
        val users = List(3) { userRepository.saveTestUser() }
        organizationMemberRepository.saveTestMember(organization, users[0], OrganizationRole.ADMIN)
        organizationMemberRepository.saveTestMember(organization, users[1], OrganizationRole.MEMBER)
        users.forEach { saveFollow(organization, it) }

        // When
        val response = searchOrganizations("keyword" to "길드")

        // Then
        val expectedOrganization =
            mapOf(
                "id" to organization.id.toString(),
                "name" to "운영 DB 길드",
                "excerpt" to mapOf("text" to "운영 중인 DB를 함께 돌보는 모임", "isCutAtStart" to false, "isCutAtEnd" to false),
                "logoUrl" to null,
                "memberCount" to 2,
                "followerCount" to 3,
            )
        response.body("data.content", equalTo(listOf(expectedOrganization)))
    }

    @Test
    @DisplayName("한 글자로 찾으면 이름에 든 조직만 나오고 소개에만 든 조직은 나오지 않는다")
    fun getSearchOrganizations_singleCharacter_searchesNameOnly() {
        // Given
        saveOrganization(name = "C 언어 모임")
        saveOrganization(name = "포인터 연구회", description = "C 언어의 포인터를 다룬다")

        // When
        val response = searchOrganizations("keyword" to "c")

        // Then
        response.body("data.content.name", contains("C 언어 모임"))
    }

    @Test
    @DisplayName("2개씩 이어 찾으면 이름이 같은 조직, 시작하는 조직, 가운데에 든 조직, 소개에만 든 조직 순서이고 그 안에서는 최신순이다")
    fun getSearchOrganizations_followingNextCursor_returnsEveryOrganizationOnceInOrder() {
        // Given
        saveOrganization(name = "DB", daysAfter = 1)
        saveOrganization(name = "DB 모임", daysAfter = 3)
        saveOrganization(name = "DB 길드", daysAfter = 2)
        saveOrganization(name = "운영 DB", daysAfter = 4)
        saveOrganization(name = "쿼리 연구회", description = "느린 DB를 고친다", daysAfter = 5)
        saveOrganization(name = "캐시 연구회", description = "캐시를 다룬다", daysAfter = 6)

        // When
        val firstPage = searchOrganizations("keyword" to "db", "size" to 2).extract().jsonPath()
        val pages =
            generateSequence(firstPage) { page ->
                page.getString("data.nextCursor")?.let { cursor ->
                    searchOrganizations("keyword" to "db", "size" to 2, "cursor" to cursor).extract().jsonPath()
                }
            }.take(5).toList()

        // Then
        assertThat(pages.map { it.getList<String>("data.content.name") })
            .containsExactly(listOf("DB", "DB 모임"), listOf("DB 길드", "운영 DB"), listOf("쿼리 연구회"))
        assertThat(pages.map { it.getBoolean("data.hasNext") }).containsExactly(true, true, false)
    }

    @Test
    @DisplayName("풀 수 없는 커서로 찾으면 맞는 조직이 있어도 빈 페이지를 받는다")
    fun getSearchOrganizations_brokenCursor_returnsEmptyPage() {
        // Given
        saveOrganization(name = "DB 길드")

        // When
        val firstPage = searchOrganizations("keyword" to "db")
        val brokenCursorPage = searchOrganizations("keyword" to "db", "cursor" to "broken-cursor")

        // Then
        firstPage.body("data.content", hasSize<Any>(1))
        brokenCursorPage
            .body("data.content", empty<Any>())
            .body("data.hasNext", equalTo(false))
            .body("data.nextCursor", nullValue())
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    @DisplayName("검색어나 페이지 크기가 규칙에 맞지 않으면 400과 그 칸의 이유를 받는다")
    fun getSearchOrganizations_invalidRequest_returnsBadRequestWithReason(
        situation: String,
        queryParams: Map<String, Any>,
        invalidParameterName: String,
    ) {
        // When
        val response = requestSearchOrganizations(queryParams)

        // Then
        response
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(HttpStatus.BAD_REQUEST.value()))
        val errors = response.extract().jsonPath().getMap<String, String>("data.errors")
        assertThat(errors.keys.map { it.substringAfterLast('.') }).containsExactly(invalidParameterName)
        assertThat(errors.values).allSatisfy { reason -> assertThat(reason).isNotBlank() }
    }

    @Test
    @DisplayName("크기를 정하지 않으면 20개가 저마다 자기 로고, 멤버 수, 팔로워 수로 나오고, 1개일 때와 같은 DB 조회 횟수로 찾는다")
    fun getSearchOrganizations_moreOrganizations_keepsStatementCountAndOwnValues() {
        // Given
        doAnswer {
            "$IMAGE_HOST/${it.getArgument<String>(
                0,
            )}"
        }.`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
        val users = List(4) { userRepository.saveTestUser() }
        saveOrganizationWithOwnValues(name = "쿼리 길드", number = 3, users = users)
        repeat(21) { saveOrganizationWithOwnValues(name = "백업 모임 $it", number = it, users = users) }
        lateinit var twentyOrganizations: List<Map<String, Any?>>

        // When
        val oneOrganizationStatementCount =
            sqlStatementCounter.countStatements { searchOrganizations("keyword" to "쿼리").body("data.content", hasSize<Any>(1)) }
        val twentyOrganizationsStatementCount =
            sqlStatementCounter.countStatements {
                twentyOrganizations = searchOrganizations("keyword" to "백업").extract().jsonPath().getList("data.content")
            }

        // Then
        val expectedValues = (20 downTo 1).map { listOf("백업 모임 $it", "$IMAGE_HOST/logo-$it.png", it % 4, it % 5) }
        assertThat(twentyOrganizations.map { listOf(it["name"], it["logoUrl"], it["memberCount"], it["followerCount"]) })
            .isEqualTo(expectedValues)
        assertThat(oneOrganizationStatementCount).isPositive()
        assertThat(twentyOrganizationsStatementCount).isEqualTo(oneOrganizationStatementCount)
    }

    @Test
    @DisplayName("API 문서에 getSearchOrganizations가 있고, 검색어가 필수이며, 400 응답이 보인다")
    fun getSearchOrganizations_apiDocs_showRequiredKeywordAndBadRequest() {
        // When
        val response = jwtTokenProvider.requestAs(null).`when`().get("/v3/api-docs").then()

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("$API_DOCS_PATH.operationId", equalTo("getSearchOrganizations"))
            .body("$API_DOCS_PATH.parameters.find { it.name == 'keyword' }.required", equalTo(true))
            .body("$API_DOCS_PATH.responses.'400'.content.'application/json'.examples.validation_error.value.status", equalTo(400))
    }

    // 멤버 수와 팔로워 수의 짝이 번호 20개 안에서 겹치지 않아, 다른 조직의 값이 섞이면 드러난다.
    private fun saveOrganizationWithOwnValues(
        name: String,
        number: Int,
        users: List<User>,
    ) {
        val organization = saveOrganization(name = name, daysAfter = number.toLong())
        val logo =
            attachmentRepository.saveTestAttachment(
                referenceId = organization.id,
                objectKey = "logo-$number.png",
                status = AttachmentStatus.CONFIRMED,
            )
        organizationRepository.save(organization.apply { logoAttachmentId = logo.id })
        users.take(number % 4).forEach { organizationMemberRepository.saveTestMember(organization, it, OrganizationRole.MEMBER) }
        users.take(number % 5).forEach { saveFollow(organization, it) }
    }

    private fun saveOrganization(
        name: String,
        description: String? = null,
        daysAfter: Long = 0,
    ): Organization {
        val organization = Organization(name = name, description = description, logoAttachmentId = null)
        organization.createdAt = Instant.parse("2026-01-01T00:00:00Z").plus(daysAfter, ChronoUnit.DAYS)
        return organizationRepository.save(organization)
    }

    private fun saveFollow(
        organization: Organization,
        follower: User,
    ) = organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = follower))

    private fun searchOrganizations(vararg queryParams: Pair<String, Any>): ValidatableResponse =
        requestSearchOrganizations(queryParams.toMap()).statusCode(HttpStatus.OK.value())

    private fun requestSearchOrganizations(queryParams: Map<String, Any>): ValidatableResponse =
        jwtTokenProvider.requestAs(null).queryParams(queryParams).`when`().get("/open-api/search/organizations").then()

    companion object {
        private const val API_DOCS_PATH = "paths.'/open-api/search/organizations'.get"
        private const val IMAGE_HOST = "https://cdn.example.com"

        @JvmStatic
        fun invalidRequests(): List<Arguments> =
            SearchPostIntegrationTest.invalidRequests() +
                listOf(
                    arguments("검색어가 전각 공백과 제어 문자뿐임", mapOf("keyword" to "\u3000\u001C"), "keyword"),
                    arguments("페이지 크기가 101임", mapOf("keyword" to "postgresql", "size" to 101), "size"),
                )
    }
}
