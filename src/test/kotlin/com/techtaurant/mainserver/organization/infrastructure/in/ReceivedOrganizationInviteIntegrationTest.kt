package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationInviteRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@DisplayName("조직 초대 수락·거절·내가 받은 초대 목록 통합 테스트")
class ReceivedOrganizationInviteIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var organizationInviteRepository: OrganizationInviteRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("내가 받은 초대 목록은 만료·취소된 초대와 다른 사람의 초대를 빼고 조직 이름과 초대한 사람을 보여 준다")
    fun getReceivedPendingInvites_returnsOnlyMyActivePendingInvites() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val pendingInvite = saveInvite(organization, invitee = invitee, inviter = admin, role = OrganizationRole.ADMIN)
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른조직")
        val otherAdmin = saveMember(otherOrganization, OrganizationRole.ADMIN)
        saveInvite(otherOrganization, invitee = invitee, inviter = otherAdmin, expiresAt = Instant.now().minusSeconds(1))
        saveInvite(otherOrganization, invitee = invitee, inviter = otherAdmin, status = OrganizationInviteStatus.CANCELED)
        saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin)

        // When & Then
        jwtTokenProvider.requestAs(invitee)
            .`when`()
            .get("/api/users/me/organization-invites")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.inviteId", contains(pendingInvite.id.toString()))
            .body("data[0].organizationId", equalTo(organization.id.toString()))
            .body("data[0].organizationName", equalTo(organization.name))
            .body("data[0].inviter.id", equalTo(admin.id.toString()))
            .body("data[0].inviter.name", equalTo(admin.name))
            .body("data[0].role", equalTo("ADMIN"))
            .body("data[0].expiresAt", equalTo(pendingInvite.expiresAt.toString()))
    }

    @Test
    @DisplayName("받은 초대마다 초대한 관리자의 ID·이름·아이디·프로필 이미지가 inviter에 담긴다")
    fun getReceivedPendingInvites_returnsInviterSummary() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = userRepository.saveTestUser(name = "코틀린김", handle = "kotlin.kim")
        organizationMemberRepository.saveTestMember(organization = organization, user = admin, role = OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        saveInvite(organization, invitee = invitee, inviter = admin)

        // When & Then
        getReceivedPendingInvites(invitee)
            .statusCode(HttpStatus.OK.value())
            .body("data.inviter", contains(userSummaryBodyOf(admin)))
    }

    @Test
    @DisplayName("초대한 관리자에게 사진이 없으면 프로필 이미지는 기본 이미지가 아니라 null이다")
    fun getReceivedPendingInvites_inviterWithoutImage_returnsNullProfileImageUrl() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = userRepository.saveTestUser(profileImageUrl = "")
        organizationMemberRepository.saveTestMember(organization = organization, user = admin, role = OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        saveInvite(organization, invitee = invitee, inviter = admin)

        // When & Then
        getReceivedPendingInvites(invitee)
            .statusCode(HttpStatus.OK.value())
            .body("data[0].inviter", hasEntry<String, Any?>("profileImageUrl", null))
    }

    @Test
    @DisplayName("초대받은 사용자가 수락하면 초대에 적힌 역할의 멤버가 되고 초대는 수락 상태가 된다")
    fun acceptInvite_byInvitee_registersMember() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val invite = saveInvite(organization, invitee = invitee, inviter = admin, role = OrganizationRole.ADMIN)

        // When & Then
        respondToInvite(invitee, invite, "accept").statusCode(HttpStatus.OK.value())
        val member = organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, invitee.id!!)
        assertThat(member?.role).isEqualTo(OrganizationRole.ADMIN)
        assertThat(organizationInviteRepository.findById(invite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.ACCEPTED)
    }

    @Test
    @DisplayName("만료 시각이 지난 초대를 수락하면 410을 반환하고 멤버로 등록하지 않는다")
    fun acceptInvite_expiredInvite_returnsGone() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val invite = saveInvite(organization, invitee = invitee, inviter = admin, expiresAt = Instant.now().minusSeconds(1))

        // When & Then
        respondToInvite(invitee, invite, "accept")
            .statusCode(HttpStatus.GONE.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_INVITE_EXPIRED.getCustomStatusCode()))
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, invitee.id!!)).isNull()
    }

    @Test
    @DisplayName("다른 사람이 받은 초대를 수락하거나 거절하면 403을 반환하고 초대는 대기 중으로 남는다")
    fun respondToInvite_byOtherUser_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val otherUser = userRepository.saveTestUser()
        val invite = saveInvite(organization, invitee = invitee, inviter = admin)

        // When & Then
        listOf("accept", "decline").forEach { action ->
            respondToInvite(otherUser, invite, action)
                .statusCode(HttpStatus.FORBIDDEN.value())
                .body("status", equalTo(OrganizationStatus.ORGANIZATION_INVITE_INVITEE_MISMATCH.getCustomStatusCode()))
        }
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, otherUser.id!!)).isNull()
        assertThat(organizationInviteRepository.findById(invite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.PENDING)
    }

    @Test
    @DisplayName("초대받은 사용자가 거절하면 초대는 거절 상태가 되고 멤버로 등록하지 않는다")
    fun declineInvite_byInvitee_declinesInvite() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val invite = saveInvite(organization, invitee = invitee, inviter = admin)

        // When & Then
        respondToInvite(invitee, invite, "decline").statusCode(HttpStatus.OK.value())
        assertThat(organizationInviteRepository.findById(invite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.DECLINED)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, invitee.id!!)).isNull()
    }

    @Test
    @DisplayName("이미 취소된 초대를 수락하면 404를 반환하고 멤버로 등록하지 않는다")
    fun acceptInvite_canceledInvite_returnsNotFound() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val invite = saveInvite(organization, invitee = invitee, inviter = admin, status = OrganizationInviteStatus.CANCELED)

        // When & Then
        respondToInvite(invitee, invite, "accept")
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND.getCustomStatusCode()))
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, invitee.id!!)).isNull()
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization = organization, user = user, role = role)
        return user
    }

    private fun saveInvite(
        organization: Organization,
        invitee: User,
        inviter: User,
        role: OrganizationRole = OrganizationRole.MEMBER,
        expiresAt: Instant = Instant.now().plus(INVITE_VALID_DURATION).truncatedTo(ChronoUnit.SECONDS),
        status: OrganizationInviteStatus = OrganizationInviteStatus.PENDING,
    ): OrganizationInvite =
        organizationInviteRepository.save(
            OrganizationInvite(
                organization = organization,
                invitee = invitee,
                inviter = inviter,
                role = role,
                expiresAt = expiresAt,
                status = status,
            ),
        )

    private fun getReceivedPendingInvites(invitee: User): ValidatableResponse =
        jwtTokenProvider.requestAs(invitee)
            .`when`()
            .get("/api/users/me/organization-invites")
            .then()

    private fun respondToInvite(
        requester: User,
        invite: OrganizationInvite,
        action: String,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .post("/api/organization-invites/{inviteId}/$action", invite.id)
            .then()

    companion object {
        private val INVITE_VALID_DURATION: Duration = Duration.ofDays(7)
    }
}
