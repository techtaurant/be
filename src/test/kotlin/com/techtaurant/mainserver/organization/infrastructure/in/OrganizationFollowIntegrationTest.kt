package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.accessTokenOf
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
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
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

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
}
