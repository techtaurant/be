package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.search.dto.SearchKeyword
import com.techtaurant.mainserver.search.infrastructure.out.SearchMatchRepository
import com.techtaurant.mainserver.search.infrastructure.out.SearchTargets
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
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
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean

@DisplayName("사람 검색 목록 통합 테스트")
class SearchUserIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var searchMatchRepository: SearchMatchRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @Test
    @DisplayName("이름과 아이디 중 높은 점수로 정렬하고 동점이면 최근 가입자가 앞서며 소개만 맞으면 0점이다")
    fun findMatches_differentUserMatches_ordersByHigherScoreThenLatest() {
        // Given
        val nameMatch = saveUser(name = "dev", handle = "mydevlog", daysAfter = 1)
        val handleMatch = saveUser(name = "이수진", handle = "dev", daysAfter = 2)
        val handlePrefix = saveUser(name = "김dev수", handle = "dev.lee", daysAfter = 4)
        val namePrefix = saveUser(name = "dev 모임", handle = "mydevteam", daysAfter = 3)
        val nameContains = saveUser(name = "박dev진", handle = "park", daysAfter = 5)
        val handleContains = saveUser(name = "최서연", handle = "mydevnote", daysAfter = 6)
        val bioOnly = saveUser(name = "한지민", handle = "han", bio = "dev", daysAfter = 7)

        // When
        val found = searchMatchRepository.findMatches(SearchTargets.user(null), SearchKeyword("dev"), cursor = null, limit = 10)

        // Then
        assertThat(found.matches.map { it.nameMatchScore }).containsExactly(3, 3, 2, 2, 1, 1, 0)
        assertThat(found.matches.map { it.id }).containsExactly(
            handleMatch.id,
            nameMatch.id,
            handlePrefix.id,
            namePrefix.id,
            handleContains.id,
            nameContains.id,
            bioOnly.id,
        )
    }

    @Test
    @DisplayName("소개에만 검색어가 있는 사람도 나오고 발췌문에 그 낱말이 들어 있다")
    fun getSearchUsers_keywordOnlyInBio_returnsUserWithExcerpt() {
        // Given
        val user = saveUser(name = "김수진", bio = "느린 쿼리를 찾아요")

        // When
        val response = searchUsers("keyword" to "쿼리")

        // Then
        response
            .body("data.content.user.id", contains(user.id.toString()))
            .body("data.content[0].excerpt.text", equalTo("느린 쿼리를 찾아요"))
    }

    @Test
    @DisplayName("검색어의 밑줄은 아이디에 그대로 들어 있어야 일치한다")
    fun getSearchUsers_underscoreInHandle_matchesLiterally() {
        // Given
        saveUser(name = "수진", handle = "my.a_b.log")
        saveUser(name = "서연", handle = "my.axb.log")

        // When
        val response = searchUsers("keyword" to "a_b")

        // Then
        response.body("data.content.user.handle", contains("my.a_b.log"))
    }

    @Test
    @DisplayName("한 글자로 찾으면 이름에 든 사람은 나오고 소개에만 든 사람은 나오지 않는다")
    fun getSearchUsers_singleCharacterInNameOrBio_excludesBioOnlyMatch() {
        // Given
        saveUser(name = "한봄")
        saveUser(name = "서연", bio = "봄을 좋아해요")

        // When
        val response = searchUsers("keyword" to "봄")

        // Then
        response.body("data.content.user.name", contains("한봄"))
    }

    @Test
    @DisplayName("한 글자가 아이디에만 있어도 사람을 찾는다")
    fun getSearchUsers_singleCharacterOnlyInHandle_returnsUser() {
        // Given
        saveUser(name = "수진", handle = "quiz")

        // When
        val response = searchUsers("keyword" to "z")

        // Then
        response.body("data.content.user.handle", contains("quiz"))
    }

    @Test
    @DisplayName("소개는 검색어가 있으면 그 둘레만 자르고, 없으면 160자여도 그대로 주며, 소개가 없으면 null이다")
    fun getSearchUsers_differentBios_returnsExcerptOfBio() {
        // Given
        val longBio = "**" + "가".repeat(158)
        saveUser(name = "하나김", bio = longBio, daysAfter = 3)
        saveUser(name = "하나박", bio = "가".repeat(50) + " 하나씩 고쳐요", daysAfter = 2)
        saveUser(name = "하나이", bio = null, daysAfter = 1)

        // When
        val response = searchUsers("keyword" to "하나")

        // Then
        response
            .body("data.content.user.name", contains("하나김", "하나박", "하나이"))
            .body(
                "data.content.excerpt",
                contains(
                    mapOf("text" to longBio, "isCutAtStart" to false, "isCutAtEnd" to false),
                    mapOf("text" to "가".repeat(39) + " 하나씩 고쳐요", "isCutAtStart" to true, "isCutAtEnd" to false),
                    null,
                ),
            )
    }

    @Test
    @DisplayName("이미지를 올리지 않은 사람은 null 이미지와 팔로워 수를 정해진 필드에만 담아 준다")
    fun getSearchUsers_userWithoutImage_returnsOnlyContractFields() {
        // Given
        val user = saveUser(name = "김디비", bio = "느린 쿼리를 찾는 일을 해요")
        val followers = List(2) { userRepository.saveTestUser() }
        followers.forEach { userFollowRepository.save(UserFollow(follower = it, following = user)) }
        userFollowRepository.save(UserFollow(follower = user, following = followers.first()))

        // When
        val response = searchUsers("keyword" to "디비")

        // Then
        val expectedUser =
            mapOf(
                "user" to
                    mapOf(
                        "id" to user.id.toString(),
                        "name" to "김디비",
                        "handle" to user.handle,
                        "profileImageUrl" to null,
                        "isAgent" to false,
                    ),
                "excerpt" to mapOf("text" to "느린 쿼리를 찾는 일을 해요", "isCutAtStart" to false, "isCutAtEnd" to false),
                "followerCount" to 2,
            )
        response.body("data.content", equalTo(listOf(expectedUser)))
    }

    @Test
    @DisplayName("2명씩 이어 찾으면 이름이 같은 사람, 시작하는 사람, 가운데에 든 사람 순서이고 그 안에서는 최신순이다")
    fun getSearchUsers_followingNextCursor_returnsEveryUserOnceInOrder() {
        // Given
        saveUser(name = "하나", daysAfter = 1)
        saveUser(name = "하나박", daysAfter = 3)
        saveUser(name = "하나김", daysAfter = 2)
        saveUser(name = "김하나", daysAfter = 4)
        saveUser(name = "두리", daysAfter = 5)

        // When
        val firstPage = searchUsers("keyword" to "하나", "size" to 2).extract().jsonPath()
        val pages =
            generateSequence(firstPage) { page ->
                page.getString("data.nextCursor")?.let { cursor ->
                    searchUsers("keyword" to "하나", "size" to 2, "cursor" to cursor).extract().jsonPath()
                }
            }.take(4).toList()

        // Then
        assertThat(pages.map { it.getList<String>("data.content.user.name") })
            .containsExactly(listOf("하나", "하나박"), listOf("하나김", "김하나"))
        assertThat(pages.map { it.getBoolean("data.hasNext") }).containsExactly(true, false)
    }

    @Test
    @DisplayName("로그인하면 내가 차단한 사람만 빠지고, 로그인하지 않으면 모두 나온다")
    fun getSearchUsers_bannedUser_isExcludedOnlyForViewerWhoBanned() {
        // Given
        val viewer = userRepository.saveTestUser()
        val userBannedByViewer = saveUser(name = "하나김", daysAfter = 3)
        val userWhoBannedViewer = saveUser(name = "하나박", daysAfter = 2)
        val userBannedByOther = saveUser(name = "하나이", daysAfter = 1)
        userBanRepository.save(UserBan(user = viewer, bannedUser = userBannedByViewer))
        userBanRepository.save(UserBan(user = userWhoBannedViewer, bannedUser = viewer))
        userBanRepository.save(UserBan(user = userWhoBannedViewer, bannedUser = userBannedByOther))

        // When
        val viewerResponse = searchUsers("keyword" to "하나", viewer = viewer)
        val anonymousResponse = searchUsers("keyword" to "하나")

        // Then
        viewerResponse.body("data.content.user.name", contains("하나박", "하나이"))
        anonymousResponse.body("data.content.user.name", contains("하나김", "하나박", "하나이"))
    }

    @Test
    @DisplayName("풀 수 없는 커서로 찾으면 맞는 사람이 있어도 빈 페이지를 받는다")
    fun getSearchUsers_brokenCursor_returnsEmptyPage() {
        // Given
        saveUser(name = "하나")

        // When
        val firstPage = searchUsers("keyword" to "하나")
        val brokenCursorPage = searchUsers("keyword" to "하나", "cursor" to "broken-cursor")

        // Then
        firstPage.body("data.content", hasSize<Any>(1))
        brokenCursorPage
            .body("data.content", empty<Any>())
            .body("data.hasNext", equalTo(false))
            .body("data.nextCursor", nullValue())
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("com.techtaurant.mainserver.search.infrastructure.in.SearchOrganizationIntegrationTest#invalidRequests")
    @DisplayName("검색어나 페이지 크기가 규칙에 맞지 않으면 400과 그 칸의 이유를 받는다")
    fun getSearchUsers_invalidRequest_returnsBadRequestWithReason(
        situation: String,
        queryParams: Map<String, Any>,
        invalidParameterName: String,
    ) {
        // When
        val response = requestSearchUsers(queryParams)

        // Then
        response
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(HttpStatus.BAD_REQUEST.value()))
        val errors = response.extract().jsonPath().getMap<String, String>("data.errors")
        assertThat(errors.keys.map { it.substringAfterLast('.') }).containsExactly(invalidParameterName)
        assertThat(errors.values).allSatisfy { reason -> assertThat(reason).isNotBlank() }
    }

    @Test
    @DisplayName("크기를 정하지 않으면 20명이 저마다 자기 이미지와 팔로워 수로 나오고, 1명일 때와 같은 DB 조회 횟수로 찾는다")
    fun getSearchUsers_moreUsers_keepsStatementCountAndOwnValues() {
        // Given
        doAnswer {
            "$IMAGE_HOST/${it.getArgument<String>(
                0,
            )}"
        }.`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
        val followers = List(4) { userRepository.saveTestUser() }
        saveUserWithOwnValues(name = "하나", number = 3, followers = followers)
        repeat(21) { saveUserWithOwnValues(name = "두리 $it", number = it, followers = followers) }
        lateinit var twentyUsers: List<Map<String, Any?>>

        // When
        val oneUserStatementCount =
            sqlStatementCounter.countStatements { searchUsers("keyword" to "하나").body("data.content", hasSize<Any>(1)) }
        val twentyUsersStatementCount =
            sqlStatementCounter.countStatements {
                twentyUsers = searchUsers("keyword" to "두리").extract().jsonPath().getList("data.content")
            }

        // Then
        val expectedValues = (20 downTo 1).map { listOf("두리 $it", "$IMAGE_HOST/profile-$it.png", "소개 $it", it % 5) }
        assertThat(twentyUsers.map { ownValuesOf(it) }).isEqualTo(expectedValues)
        assertThat(oneUserStatementCount).isPositive()
        assertThat(twentyUsersStatementCount).isEqualTo(oneUserStatementCount)
    }

    @Test
    @DisplayName("API 문서에 getSearchUsers가 있고, 검색어가 필수이며, 400 응답이 보인다")
    fun getSearchUsers_apiDocs_showRequiredKeywordAndBadRequest() {
        // When
        val response = jwtTokenProvider.requestAs(null).`when`().get("/v3/api-docs").then()

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("$API_DOCS_PATH.operationId", equalTo("getSearchUsers"))
            .body("$API_DOCS_PATH.parameters.find { it.name == 'keyword' }.required", equalTo(true))
            .body("$API_DOCS_PATH.responses.'400'.content.'application/json'.examples.validation_error.value.status", equalTo(400))
    }

    private fun ownValuesOf(item: Map<String, Any?>): List<Any?> {
        val user = item["user"] as Map<*, *>
        val excerpt = item["excerpt"] as Map<*, *>
        return listOf(user["name"], user["profileImageUrl"], excerpt["text"], item["followerCount"])
    }

    private fun saveUserWithOwnValues(
        name: String,
        number: Int,
        followers: List<User>,
    ) {
        val user = saveUser(name = name, bio = "소개 $number", daysAfter = number)
        val profileImage =
            attachmentRepository.saveTestAttachment(
                referenceId = user.id,
                referenceType = AttachmentReferenceType.USER,
                objectKey = "profile-$number.png",
                status = AttachmentStatus.CONFIRMED,
            )
        userRepository.save(user.apply { serviceProfileImageAttachmentId = profileImage.id })
        followers.take(number % 5).forEach { userFollowRepository.save(UserFollow(follower = it, following = user)) }
    }

    // UserRepository.save는 가입 시각을 늘 지금으로 저장한다.
    private fun saveUser(
        name: String,
        handle: String? = null,
        bio: String? = null,
        daysAfter: Int = 0,
    ): User {
        val user = userRepository.saveTestUser(name = name, handle = handle, profileImageUrl = "")
        userRepository.save(user.apply { this.bio = bio })
        jdbcTemplate.update(
            "UPDATE users SET created_at_utc = TIMESTAMPTZ '2026-01-01T00:00:00Z' + make_interval(days => ?) WHERE id = ?",
            daysAfter,
            user.id,
        )
        return user
    }

    private fun searchUsers(
        vararg queryParams: Pair<String, Any>,
        viewer: User? = null,
    ): ValidatableResponse = requestSearchUsers(queryParams.toMap(), viewer).statusCode(HttpStatus.OK.value())

    private fun requestSearchUsers(
        queryParams: Map<String, Any>,
        viewer: User? = null,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).queryParams(queryParams).`when`().get("/open-api/search/users").then()

    companion object {
        private const val API_DOCS_PATH = "paths.'/open-api/search/users'.get"
        private const val IMAGE_HOST = "https://cdn.example.com"
    }
}
