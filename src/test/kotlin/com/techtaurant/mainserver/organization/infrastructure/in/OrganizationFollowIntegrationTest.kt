package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.Method
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import java.time.Instant
import java.util.UUID

// 팔로우한 조직이 늘어도 조회가 반복되지 않는지 호출 횟수로 확인한다.
@MockitoSpyBean(types = [OrganizationFollowRepository::class, OrganizationRepository::class, AttachmentRepository::class])
@DisplayName("조직 팔로우 통합 테스트")
class OrganizationFollowIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationFollowRepository: OrganizationFollowRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @BeforeEach
    fun stubS3() {
        doReturn(LOGO_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("로그인 사용자가 조직을 팔로우하면 팔로우가 저장되고 프로필에 팔로워 수와 팔로우 여부가 나온다")
    fun followOrganization_loggedIn_storesFollowAndShowsItInProfile() {
        // Given
        val organizationId = saveOrganization()
        val follower = userRepository.saveTestUser()

        // When
        sendFollowRequest(Method.POST, organizationId, follower).statusCode(HttpStatus.CREATED.value())

        // Then
        assertThat(organizationFollowRepository.countByOrganizationId(organizationId)).isEqualTo(1)
        getOrganization(organizationId, follower)
            .body("data.followerCount", equalTo(1))
            .body("data.isFollowing", equalTo(true))
    }

    @Test
    @DisplayName("같은 사용자가 팔로우를 두 번 보내도 둘 다 성공하고 팔로우는 하나만 남는다")
    fun followOrganization_twice_keepsSingleFollow() {
        // Given
        val organizationId = saveOrganization()
        val follower = userRepository.saveTestUser()

        // When
        sendFollowRequest(Method.POST, organizationId, follower).statusCode(HttpStatus.CREATED.value())
        sendFollowRequest(Method.POST, organizationId, follower).statusCode(HttpStatus.CREATED.value())

        // Then
        assertThat(organizationFollowRepository.countByOrganizationId(organizationId)).isEqualTo(1)
        getOrganization(organizationId, follower).body("data.followerCount", equalTo(1))
    }

    @Test
    @DisplayName("팔로우를 취소하면 그 사용자의 팔로우만 지워지고 팔로워 수가 줄며 팔로우 여부가 false가 된다")
    fun unfollowOrganization_removesOnlyRequestersFollow() {
        // Given
        val organizationId = saveOrganization()
        val follower = userRepository.saveTestUser()
        val otherFollower = userRepository.saveTestUser()
        sendFollowRequest(Method.POST, organizationId, follower).statusCode(HttpStatus.CREATED.value())
        sendFollowRequest(Method.POST, organizationId, otherFollower).statusCode(HttpStatus.CREATED.value())

        // When
        sendFollowRequest(Method.DELETE, organizationId, follower).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(organizationFollowRepository.countByOrganizationId(organizationId)).isEqualTo(1)
        getOrganization(organizationId, follower)
            .body("data.followerCount", equalTo(1))
            .body("data.isFollowing", equalTo(false))
        getOrganization(organizationId, otherFollower).body("data.isFollowing", equalTo(true))
    }

    @Test
    @DisplayName("팔로우하지 않은 조직의 팔로우를 취소해도 204이고 다른 사용자의 팔로우는 그대로다")
    fun unfollowOrganization_withoutFollow_succeedsWithoutChange() {
        // Given
        val organizationId = saveOrganization()
        val requester = userRepository.saveTestUser()
        val otherFollower = userRepository.saveTestUser()
        sendFollowRequest(Method.POST, organizationId, otherFollower).statusCode(HttpStatus.CREATED.value())

        // When & Then
        sendFollowRequest(Method.DELETE, organizationId, requester).statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(organizationFollowRepository.countByOrganizationId(organizationId)).isEqualTo(1)
    }

    @Test
    @DisplayName("한 사용자가 두 조직을 팔로우한 뒤 한 조직만 취소하면 다른 조직의 팔로우와 팔로워 수는 그대로다")
    fun unfollowOrganization_followingTwoOrganizations_keepsOtherOrganizationFollow() {
        // Given
        val organizationId = saveOrganization()
        val otherOrganizationId = requireNotNull(organizationRepository.saveTestOrganization(name = "다른 조직").id)
        val follower = userRepository.saveTestUser()
        sendFollowRequest(Method.POST, organizationId, follower).statusCode(HttpStatus.CREATED.value())
        sendFollowRequest(Method.POST, otherOrganizationId, follower).statusCode(HttpStatus.CREATED.value())

        // When
        sendFollowRequest(Method.DELETE, organizationId, follower).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        getOrganization(organizationId, follower)
            .body("data.followerCount", equalTo(0))
            .body("data.isFollowing", equalTo(false))
        getOrganization(otherOrganizationId, follower)
            .body("data.followerCount", equalTo(1))
            .body("data.isFollowing", equalTo(true))
    }

    @Test
    @DisplayName("두 사용자가 각각 팔로우하면 팔로워 수는 2이고 팔로우 여부는 사용자마다 따로 나온다")
    fun getOrganization_twoFollowers_countsBothAndShowsOwnFollowState() {
        // Given
        val organizationId = saveOrganization()
        val firstFollower = userRepository.saveTestUser()
        val secondFollower = userRepository.saveTestUser()
        val stranger = userRepository.saveTestUser()
        sendFollowRequest(Method.POST, organizationId, firstFollower)
        sendFollowRequest(Method.POST, organizationId, secondFollower)

        // When & Then
        getOrganization(organizationId, firstFollower)
            .body("data.followerCount", equalTo(2))
            .body("data.isFollowing", equalTo(true))
        getOrganization(organizationId, secondFollower)
            .body("data.followerCount", equalTo(2))
            .body("data.isFollowing", equalTo(true))
        getOrganization(organizationId, stranger)
            .body("data.followerCount", equalTo(2))
            .body("data.isFollowing", equalTo(false))
    }

    @Test
    @DisplayName("비로그인 사용자는 팔로워 수를 보고 팔로우 여부는 false다")
    fun getOrganization_anonymous_showsFollowerCountAndNotFollowing() {
        // Given
        val organizationId = saveOrganization()
        val follower = userRepository.saveTestUser()
        sendFollowRequest(Method.POST, organizationId, follower)

        // When & Then
        getOrganization(organizationId, viewer = null)
            .body("data.followerCount", equalTo(1))
            .body("data.isFollowing", equalTo(false))
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Method::class, names = ["POST", "DELETE"])
    @DisplayName("없는 조직이면 404를 반환한다")
    fun followOrganization_missingOrganization_returnsNotFound(method: Method) {
        // Given
        val requester = userRepository.saveTestUser()

        // When & Then
        sendFollowRequest(method, UUID.randomUUID(), requester)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Method::class, names = ["POST", "DELETE"])
    @DisplayName("비로그인 사용자의 요청은 401을 반환하고 팔로우를 바꾸지 않는다")
    fun followOrganization_anonymous_returnsUnauthorized(method: Method) {
        // Given
        val organizationId = saveOrganization()

        // When & Then
        sendFollowRequest(method, organizationId, requester = null)
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
        assertThat(organizationFollowRepository.countByOrganizationId(organizationId)).isZero()
    }

    @Test
    @DisplayName("탈퇴한 사용자의 토큰으로 팔로우하면 404를 반환하고 팔로우도 저장되지 않는다")
    fun followOrganization_withdrawnUser_returnsNotFound() {
        // Given
        val organizationId = saveOrganization()
        val withdrawnUser = userRepository.saveTestUser()
        userRepository.delete(withdrawnUser)

        // When & Then
        sendFollowRequest(Method.POST, organizationId, withdrawnUser)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(UserStatus.USER_NOT_FOUND.getCustomStatusCode()))
        assertThat(organizationFollowRepository.countByOrganizationId(organizationId)).isZero()
    }

    @Test
    @DisplayName("내가 팔로우한 조직을 최근에 팔로우한 순서로 이름과 함께 돌려준다")
    fun getMyOrganizationFollows_severalFollows_returnsLatestFollowedFirst() {
        // Given
        val follower = userRepository.saveTestUser()
        val secondFollowed = organizationRepository.saveTestOrganization(name = "다 조직")
        val lastFollowed = organizationRepository.saveTestOrganization(name = "나 조직")
        val firstFollowed = organizationRepository.saveTestOrganization(name = "가 조직")
        val firstFollowedAt = Instant.parse("2026-01-01T00:00:00Z")
        saveFollow(lastFollowed, follower, followedAt = firstFollowedAt.plusSeconds(20))
        saveFollow(firstFollowed, follower, followedAt = firstFollowedAt)
        saveFollow(secondFollowed, follower, followedAt = firstFollowedAt.plusSeconds(10))

        // When & Then
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(lastFollowed.id.toString(), secondFollowed.id.toString(), firstFollowed.id.toString()))
            .body("data.name", contains("나 조직", "다 조직", "가 조직"))
    }

    @Test
    @DisplayName("팔로우한 시각이 같으면 팔로우 id가 큰 조직부터 돌려준다")
    fun getMyOrganizationFollows_sameFollowedAt_returnsLargerFollowIdFirst() {
        // Given
        val follower = userRepository.saveTestUser()
        val middleFollowIdOrganization = organizationRepository.saveTestOrganization(name = "다 조직")
        val largestFollowIdOrganization = organizationRepository.saveTestOrganization(name = "나 조직")
        val smallestFollowIdOrganization = organizationRepository.saveTestOrganization(name = "가 조직")
        val followedAt = Instant.parse("2026-01-01T00:00:00Z")
        saveFollow(largestFollowIdOrganization, follower, followedAt, UUID.fromString("00000000-0000-7000-8000-000000000003"))
        saveFollow(smallestFollowIdOrganization, follower, followedAt, UUID.fromString("00000000-0000-7000-8000-000000000001"))
        saveFollow(middleFollowIdOrganization, follower, followedAt, UUID.fromString("00000000-0000-7000-8000-000000000002"))

        // When & Then
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("data.name", contains("나 조직", "다 조직", "가 조직"))
    }

    @Test
    @DisplayName("팔로우를 취소한 조직은 내 팔로우 목록에서 빠진다")
    fun getMyOrganizationFollows_afterUnfollow_excludesUnfollowedOrganization() {
        // Given
        val follower = userRepository.saveTestUser()
        val unfollowedOrganizationId = saveOrganization()
        val followedOrganizationId = requireNotNull(organizationRepository.saveTestOrganization(name = "다른 조직").id)
        sendFollowRequest(Method.POST, unfollowedOrganizationId, follower).statusCode(HttpStatus.CREATED.value())
        sendFollowRequest(Method.POST, followedOrganizationId, follower).statusCode(HttpStatus.CREATED.value())
        sendFollowRequest(Method.DELETE, unfollowedOrganizationId, follower).statusCode(HttpStatus.NO_CONTENT.value())

        // When & Then
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(followedOrganizationId.toString()))
    }

    @Test
    @DisplayName("다른 사람이 팔로우한 조직은 내 팔로우 목록에 나오지 않는다")
    fun getMyOrganizationFollows_otherUsersFollow_returnsOnlyMine() {
        // Given
        val follower = userRepository.saveTestUser()
        val otherFollower = userRepository.saveTestUser()
        val myOrganization = organizationRepository.saveTestOrganization()
        val othersOrganization = organizationRepository.saveTestOrganization(name = "다른 사람이 팔로우한 조직")
        saveFollow(myOrganization, follower)
        saveFollow(othersOrganization, otherFollower)

        // When & Then
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(myOrganization.id.toString()))
    }

    @Test
    @DisplayName("팔로우한 조직에 로고가 있으면 로고 주소를, 없으면 null을 돌려준다")
    fun getMyOrganizationFollows_withAndWithoutLogo_returnsLogoUrlOrNull() {
        // Given
        val follower = userRepository.saveTestUser()
        val organizationWithLogo = organizationRepository.saveTestOrganization()
        saveLogo(organizationWithLogo)
        val organizationWithoutLogo = organizationRepository.saveTestOrganization(name = "로고 없는 조직")
        saveFollow(organizationWithLogo, follower)
        saveFollow(organizationWithoutLogo, follower)

        // When & Then
        val itemWithLogo = "data.find { it.id == '${organizationWithLogo.id}' }"
        val itemWithoutLogo = "data.find { it.id == '${organizationWithoutLogo.id}' }"
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("$itemWithLogo.logoUrl", equalTo(LOGO_URL))
            .body(itemWithoutLogo, hasKey<String>("logoUrl"))
            .body("$itemWithoutLogo.logoUrl", nullValue())
    }

    @Test
    @DisplayName("팔로우한 조직이 없으면 빈 배열을 돌려준다")
    fun getMyOrganizationFollows_noFollow_returnsEmptyList() {
        // Given
        val requester = userRepository.saveTestUser()

        // When & Then
        getMyOrganizationFollows(requester)
            .statusCode(HttpStatus.OK.value())
            .body("data", empty<Any>())
    }

    @Test
    @DisplayName("로그인하지 않고 내 팔로우 목록을 부르면 401을 반환한다")
    fun getMyOrganizationFollows_anonymous_returnsUnauthorized() {
        getMyOrganizationFollows(requester = null)
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    @Test
    @DisplayName("팔로우한 조직을 읽는 사이에 지워진 조직은 빠지고 나머지만 돌려준다")
    fun getMyOrganizationFollows_organizationDeletedWhileReading_excludesDeletedOrganization() {
        // Given
        val follower = userRepository.saveTestUser()
        val remainingOrganizationId = saveOrganization()
        val deletedOrganizationId = UUID.randomUUID()
        doReturn(listOf(deletedOrganizationId, remainingOrganizationId))
            .`when`(organizationFollowRepository).findOrganizationIdsByUserId(follower.id!!)

        // When & Then
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(remainingOrganizationId.toString()))
    }

    @Test
    @DisplayName("팔로우한 조직이 하나에서 셋으로 늘어도 내 팔로우 목록의 조회 횟수는 그대로다")
    fun getMyOrganizationFollows_moreFollows_keepsRepositoryCallCount() {
        // Given
        val singleFollower = userRepository.saveTestUser()
        val multipleFollower = userRepository.saveTestUser()
        val organizations = listOf("가 조직", "나 조직", "다 조직").map { organizationRepository.saveTestOrganization(name = it) }
        organizations.forEach { saveLogo(it) }
        saveFollow(organizations.first(), singleFollower)
        organizations.forEach { saveFollow(it, multipleFollower) }

        // When
        val callsForOneFollow = repositoryCallsOfMyOrganizationFollows(singleFollower, expectedFollowCount = 1)
        val callsForThreeFollows = repositoryCallsOfMyOrganizationFollows(multipleFollower, expectedFollowCount = 3)

        // Then
        assertThat(callsForThreeFollows).isNotEmpty().isEqualTo(callsForOneFollow)
    }

    private fun repositoryCallsOfMyOrganizationFollows(
        follower: User,
        expectedFollowCount: Int,
    ): List<String> {
        val repositories = arrayOf(organizationFollowRepository, organizationRepository, attachmentRepository)
        Mockito.clearInvocations(*repositories)
        getMyOrganizationFollows(follower)
            .statusCode(HttpStatus.OK.value())
            .body("data.size()", equalTo(expectedFollowCount))
        return repositories.flatMap { repository -> Mockito.mockingDetails(repository).invocations.map { it.method.name } }
    }

    private fun getMyOrganizationFollows(requester: User?): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .get("/api/users/me/organization-follows")
            .then()

    private fun saveFollow(
        organization: Organization,
        follower: User,
        followedAt: Instant = Instant.now(),
        followId: UUID? = null,
    ) {
        organizationFollowRepository.saveIfAbsent(
            OrganizationFollow(organization = organization, user = follower).apply {
                id = followId
                createdAt = followedAt
            },
        )
    }

    private fun saveLogo(organization: Organization) {
        val logo =
            attachmentRepository.saveTestAttachment(
                referenceId = organization.id,
                objectKey = "organizations/${organization.id}/logo.png",
                status = AttachmentStatus.CONFIRMED,
            )
        organization.logoAttachmentId = logo.id
        organizationRepository.save(organization)
    }

    private fun sendFollowRequest(
        method: Method,
        organizationId: UUID,
        requester: User?,
    ): ValidatableResponse =
        given()
            .apply { requester?.let { cookie(JwtConstants.ACCESS_TOKEN_COOKIE, jwtTokenProvider.accessTokenOf(it)) } }
            .`when`()
            .request(method, "/api/organizations/{organizationId}/follow", organizationId)
            .then()

    private fun getOrganization(
        organizationId: UUID,
        viewer: User?,
    ): ValidatableResponse =
        given()
            .apply { viewer?.let { cookie(JwtConstants.ACCESS_TOKEN_COOKIE, jwtTokenProvider.accessTokenOf(it)) } }
            .`when`()
            .get("/open-api/organizations/{organizationId}", organizationId)
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun saveOrganization(): UUID = requireNotNull(organizationRepository.saveTestOrganization().id)

    companion object {
        private const val LOGO_URL = "https://cdn.example.com/organizations/logo.png"
    }
}
