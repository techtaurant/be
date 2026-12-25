package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("조직 멤버 역할 변경·내보내기 통합 테스트")
class OrganizationMemberManagementIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("관리자는 멤버를 관리자로 바꿀 수 있다")
    fun updateMemberRole_byAdmin_changesRole() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        updateMemberRole(requester = admin, organization = organization, target = member, role = OrganizationRole.ADMIN)
            .statusCode(HttpStatus.OK.value())
        assertThat(findRole(organization, member)).isEqualTo(OrganizationRole.ADMIN)
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 역할을 바꾸면 403을 반환하고 역할은 그대로다")
    fun updateMemberRole_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        updateMemberRole(requester = member, organization = organization, target = admin, role = OrganizationRole.MEMBER)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(findRole(organization, admin)).isEqualTo(OrganizationRole.ADMIN)
    }

    @Test
    @DisplayName("마지막 관리자가 자신을 강등하면 409를 반환하고 관리자로 남는다")
    fun updateMemberRole_lastAdmin_returnsConflict() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        updateMemberRole(requester = admin, organization = organization, target = admin, role = OrganizationRole.MEMBER)
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED.getCustomStatusCode()))
        assertThat(findRole(organization, admin)).isEqualTo(OrganizationRole.ADMIN)
    }

    @Test
    @DisplayName("다른 관리자가 있으면 관리자를 강등할 수 있다")
    fun updateMemberRole_anotherAdminExists_demotesAdmin() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val otherAdmin = saveMember(organization, OrganizationRole.ADMIN)

        // When & Then
        updateMemberRole(requester = admin, organization = organization, target = otherAdmin, role = OrganizationRole.MEMBER)
            .statusCode(HttpStatus.OK.value())
        assertThat(findRole(organization, otherAdmin)).isEqualTo(OrganizationRole.MEMBER)
    }

    @Test
    @DisplayName("조직 멤버가 아닌 사용자의 역할을 바꾸면 404를 반환한다")
    fun updateMemberRole_targetNotMember_returnsNotFound() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val outsider = userRepository.saveTestUser()

        // When & Then
        updateMemberRole(requester = admin, organization = organization, target = outsider, role = OrganizationRole.ADMIN)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("관리자는 멤버를 내보낼 수 있다")
    fun deleteMember_byAdmin_removesMember() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        deleteMember(requester = admin, organization = organization, target = member)
            .statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findRole(organization, member)).isNull()
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 다른 멤버를 내보내면 403을 반환하고 멤버는 남는다")
    fun deleteMember_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val otherMember = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        deleteMember(requester = member, organization = organization, target = otherMember)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(findRole(organization, otherMember)).isEqualTo(OrganizationRole.MEMBER)
    }

    @Test
    @DisplayName("관리자가 아닌 멤버도 본인은 탈퇴할 수 있다")
    fun deleteMember_self_leavesOrganization() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        deleteMember(requester = member, organization = organization, target = member)
            .statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findRole(organization, member)).isNull()
    }

    @Test
    @DisplayName("다른 관리자가 있으면 관리자도 본인 탈퇴할 수 있다")
    fun deleteMember_adminSelfWithAnotherAdmin_leavesOrganization() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        saveMember(organization, OrganizationRole.ADMIN)

        // When & Then
        deleteMember(requester = admin, organization = organization, target = admin)
            .statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findRole(organization, admin)).isNull()
    }

    @Test
    @DisplayName("마지막 관리자가 본인 탈퇴하면 409를 반환하고 조직에 남는다")
    fun deleteMember_lastAdminSelf_returnsConflict() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        deleteMember(requester = admin, organization = organization, target = admin)
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED.getCustomStatusCode()))
        assertThat(findRole(organization, admin)).isEqualTo(OrganizationRole.ADMIN)
    }

    @Test
    @DisplayName("관리자 두 명이 동시에 탈퇴하면 한 명만 탈퇴하고 관리자 한 명이 남는다")
    fun deleteMember_twoAdminsLeaveConcurrently_keepsOneAdmin() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admins = List(2) { saveMember(organization, OrganizationRole.ADMIN) }
        val startLatch = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(admins.size)

        // When
        val statusCodeFutures =
            admins.map { admin ->
                executor.submit<Int> {
                    startLatch.await()
                    deleteMember(requester = admin, organization = organization, target = admin).extract().statusCode()
                }
            }
        startLatch.countDown()
        val statusCodes = statusCodeFutures.map { it.get(10, TimeUnit.SECONDS) }
        executor.shutdown()

        // Then
        assertThat(statusCodes).containsExactlyInAnyOrder(HttpStatus.NO_CONTENT.value(), HttpStatus.CONFLICT.value())
        assertThat(organizationMemberRepository.countByOrganizationIdAndRole(organization.id!!, OrganizationRole.ADMIN)).isEqualTo(1)
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization = organization, user = user, role = role)
        return user
    }

    private fun findRole(
        organization: Organization,
        user: User,
    ): OrganizationRole? = organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, user.id!!)?.role

    private fun updateMemberRole(
        requester: User,
        organization: Organization,
        target: User,
        role: OrganizationRole,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(mapOf("role" to role.name))
            .`when`()
            .patch("/api/organizations/{organizationId}/members/{targetUserId}", organization.id, target.id)
            .then()

    private fun deleteMember(
        requester: User,
        organization: Organization,
        target: User,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .delete("/api/organizations/{organizationId}/members/{targetUserId}", organization.id, target.id)
            .then()
}
