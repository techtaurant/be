package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.everyItem
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

@DisplayName("사용자 소속 조직 목록 통합 테스트")
class UserOrganizationOpenApiIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("관리자인 조직이 먼저 나오고 같은 역할 안에서는 가입한 순서이며, 조직 이름·로고·역할을 돌려준다")
    fun getUserOrganizations_returnsAdminOrganizationsFirstInJoinedOrder() {
        // Given
        val user = userRepository.saveTestUser()
        val firstJoinedAt = Instant.parse("2026-01-01T00:00:00Z")
        val firstMemberOrganization = organizationRepository.saveTestOrganization(name = "먼저 가입한 조직")
        val laterAdminOrganization = organizationRepository.saveTestOrganization(name = "나중에 만든 조직")
        val laterMemberOrganization = organizationRepository.saveTestOrganization(name = "나중에 가입한 조직")
        val firstAdminOrganization = organizationRepository.saveTestOrganization(name = "먼저 만든 조직")
        organizationMemberRepository.saveTestMember(firstMemberOrganization, user, OrganizationRole.MEMBER, firstJoinedAt)
        organizationMemberRepository.saveTestMember(firstAdminOrganization, user, OrganizationRole.ADMIN, firstJoinedAt.plusSeconds(10))
        organizationMemberRepository.saveTestMember(laterMemberOrganization, user, OrganizationRole.MEMBER, firstJoinedAt.plusSeconds(20))
        organizationMemberRepository.saveTestMember(laterAdminOrganization, user, OrganizationRole.ADMIN, firstJoinedAt.plusSeconds(30))
        val otherUser = userRepository.saveTestUser()
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른 사람 조직")
        organizationMemberRepository.saveTestMember(otherOrganization, otherUser, OrganizationRole.ADMIN, firstJoinedAt)

        // When & Then
        getUserOrganizations(requireNotNull(user.id))
            .statusCode(HttpStatus.OK.value())
            .body(
                "data.id",
                contains(
                    firstAdminOrganization.id.toString(),
                    laterAdminOrganization.id.toString(),
                    firstMemberOrganization.id.toString(),
                    laterMemberOrganization.id.toString(),
                ),
            )
            .body("data.name", contains("먼저 만든 조직", "나중에 만든 조직", "먼저 가입한 조직", "나중에 가입한 조직"))
            .body("data.role", contains("ADMIN", "ADMIN", "MEMBER", "MEMBER"))
            .body("data.logoUrl", everyItem(nullValue()))
    }

    @Test
    @DisplayName("속한 조직이 없으면 빈 배열을 돌려준다")
    fun getUserOrganizations_noMembership_returnsEmptyList() {
        // Given
        val user = userRepository.saveTestUser()

        // When & Then
        getUserOrganizations(requireNotNull(user.id))
            .statusCode(HttpStatus.OK.value())
            .body("data", empty<Any>())
    }

    @Test
    @DisplayName("없는 사용자면 404를 돌려준다")
    fun getUserOrganizations_unknownUser_returnsNotFound() {
        getUserOrganizations(UUID.randomUUID())
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(UserStatus.USER_NOT_FOUND.getCustomStatusCode()))
    }

    private fun getUserOrganizations(userId: UUID): ValidatableResponse =
        given()
            .`when`()
            .get("/open-api/users/{userId}/organizations", userId)
            .then()
}
