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
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@DisplayName("조직 초대 보내기·취소·대기 목록 통합 테스트")
class OrganizationInviteIntegrationTest : IntegrationTest() {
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
    @DisplayName("관리자가 초대하면 이미 멤버이거나 대기 중인 사용자는 건너뛰고 나머지만 7일 만료로 초대한다")
    fun createInvites_skipsMembersAndPendingInvitees() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val pendingInvitee = userRepository.saveTestUser()
        saveInvite(organization, invitee = pendingInvitee, inviter = admin)
        val newInvitee = userRepository.saveTestUser()
        val requestedAt = Instant.now()

        // When & Then
        createInvites(admin, organization, listOf(member, pendingInvitee, newInvitee, newInvitee), OrganizationRole.ADMIN)
            .statusCode(HttpStatus.CREATED.value())
            .body("data.inviteeUserId", contains(member.id.toString(), pendingInvitee.id.toString(), newInvitee.id.toString()))
            .body("data.result", contains("ALREADY_MEMBER", "ALREADY_INVITED", "INVITED"))
        val newInvite = findInvites(organization, OrganizationInviteStatus.PENDING).single { it.invitee.id == newInvitee.id }
        assertThat(newInvite.role).isEqualTo(OrganizationRole.ADMIN)
        assertThat(newInvite.inviter.id).isEqualTo(admin.id)
        assertThat(
            newInvite.expiresAt,
        ).isBetween(requestedAt.plus(INVITE_VALID_DURATION).minusMillis(1), Instant.now().plus(INVITE_VALID_DURATION))
        assertThat(findInvites(organization, OrganizationInviteStatus.PENDING)).hasSize(2)
    }

    @Test
    @DisplayName("초대하면 새로 초대된 사용자에게만 초대 알림이 가고 알림 목록에는 초대한 관리자와 조직 이름이 담긴 문구로 보인다")
    fun createInvites_notifiesOnlyNewlyInvitedUsers() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val newInvitee = userRepository.saveTestUser()

        // When
        createInvites(admin, organization, listOf(member, newInvitee), OrganizationRole.MEMBER)
            .statusCode(HttpStatus.CREATED.value())

        // Then
        getNotifications(newInvitee)
            .body("data.content", hasSize<Any>(1))
            .body("data.content[0].type", equalTo("ORGANIZATION_INVITE"))
            .body(
                "data.content[0].payloadHtml",
                equalTo("<div><span><strong>${admin.name}</strong>님이 회원님을 <strong>${organization.name}</strong> 조직에 초대했습니다.</span></div>"),
            )
            .body("data.content[0].arguments.targetType", contains("USER", "ORGANIZATION"))
            .body("data.content[0].arguments.targetId", contains(admin.id.toString(), organization.id.toString()))
        getNotifications(member).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("만료 시각이 지난 대기 초대가 있는 사용자는 다시 초대하고 지난 초대는 만료로 바꾼다")
    fun createInvites_overduePendingInvite_invitesAgain() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val overdueInvite = saveInvite(organization, invitee = invitee, inviter = admin, expiresAt = Instant.now().minusSeconds(1))

        // When & Then
        createInvites(admin, organization, listOf(invitee), OrganizationRole.MEMBER)
            .statusCode(HttpStatus.CREATED.value())
            .body("data.result", contains("INVITED"))
        assertThat(findInvites(organization, OrganizationInviteStatus.EXPIRED).map { it.id }).containsExactly(overdueInvite.id)
        assertThat(findInvites(organization, OrganizationInviteStatus.PENDING).map { it.invitee.id }).containsExactly(invitee.id)
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 초대하면 403을 반환하고 초대를 만들지 않는다")
    fun createInvites_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val invitee = userRepository.saveTestUser()

        // When & Then
        createInvites(member, organization, listOf(invitee), OrganizationRole.MEMBER)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(findInvites(organization, OrganizationInviteStatus.PENDING)).isEmpty()
    }

    @Test
    @DisplayName("대기 목록은 만료되거나 취소된 초대를 빼고 초대한 사람과 만료 시각을 보여 준다")
    fun getPendingInvites_returnsOnlyActivePendingInvites() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val pendingInvite = saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin)
        saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin, expiresAt = Instant.now().minusSeconds(1))
        saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin, status = OrganizationInviteStatus.CANCELED)

        // When & Then
        getPendingInvites(admin, organization)
            .statusCode(HttpStatus.OK.value())
            .body("data.inviteId", contains(pendingInvite.id.toString()))
            .body("data[0].invitee.id", equalTo(pendingInvite.invitee.id.toString()))
            .body("data[0].inviter.id", equalTo(admin.id.toString()))
            .body("data[0].inviter.name", equalTo(admin.name))
            .body("data[0].role", equalTo("MEMBER"))
            .body("data[0].expiresAt", equalTo(pendingInvite.expiresAt.toString()))
    }

    @Test
    @DisplayName("초대마다 초대받은 사람과 초대한 관리자의 ID·이름·아이디·프로필 이미지가 invitee와 inviter에 담긴다")
    fun getPendingInvites_returnsInviteeAndInviterSummaries() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser(name = "솔로메이커", handle = "solo.maker")
        saveInvite(organization, invitee = invitee, inviter = admin)

        // When & Then
        getPendingInvites(admin, organization)
            .statusCode(HttpStatus.OK.value())
            .body("data.invitee", contains(userSummaryBodyOf(invitee)))
            .body("data.inviter", contains(userSummaryBodyOf(admin)))
    }

    @Test
    @DisplayName("초대받은 사람과 초대한 관리자에게 사진이 없으면 프로필 이미지는 기본 이미지가 아니라 null이다")
    fun getPendingInvites_usersWithoutImage_returnsNullProfileImageUrls() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = userRepository.saveTestUser(profileImageUrl = "")
        organizationMemberRepository.saveTestMember(organization = organization, user = admin, role = OrganizationRole.ADMIN)
        saveInvite(organization, invitee = userRepository.saveTestUser(profileImageUrl = ""), inviter = admin)

        // When & Then
        getPendingInvites(admin, organization)
            .statusCode(HttpStatus.OK.value())
            .body("data[0].invitee", hasEntry<String, Any?>("profileImageUrl", null))
            .body("data[0].inviter", hasEntry<String, Any?>("profileImageUrl", null))
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 대기 목록을 보면 403을 반환한다")
    fun getPendingInvites_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        getPendingInvites(member, organization)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
    }

    @Test
    @DisplayName("관리자가 대기 중인 초대를 취소하면 취소 상태가 된다")
    fun cancelInvite_byAdmin_cancelsInvite() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invite = saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin)

        // When & Then
        cancelInvite(admin, organization, invite).statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(organizationInviteRepository.findById(invite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.CANCELED)
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 초대를 취소하면 403을 반환하고 초대는 대기 중으로 남는다")
    fun cancelInvite_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val invite = saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin)

        // When & Then
        cancelInvite(member, organization, invite)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(organizationInviteRepository.findById(invite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.PENDING)
    }

    @Test
    @DisplayName("다른 조직의 초대나 이미 취소된 초대를 취소하면 404를 반환한다")
    fun cancelInvite_notPendingInOrganization_returnsNotFound() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른조직")
        val otherAdmin = saveMember(otherOrganization, OrganizationRole.ADMIN)
        val otherOrganizationInvite = saveInvite(otherOrganization, invitee = userRepository.saveTestUser(), inviter = otherAdmin)
        val canceledInvite =
            saveInvite(organization, invitee = userRepository.saveTestUser(), inviter = admin, status = OrganizationInviteStatus.CANCELED)

        // When & Then
        listOf(otherOrganizationInvite, canceledInvite).forEach { invite ->
            cancelInvite(admin, organization, invite)
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND.getCustomStatusCode()))
        }
        assertThat(organizationInviteRepository.findById(otherOrganizationInvite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.PENDING)
    }

    @Test
    @DisplayName("초대 후보 검색은 사용자마다 이미 멤버인지, 초대 대기 중인지, 초대할 수 있는지 알려 준다")
    fun getInviteCandidates_returnsCandidateStates() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val pendingInvitee = userRepository.saveTestUser()
        saveInvite(organization, invitee = pendingInvitee, inviter = admin)
        val invitableUser = userRepository.saveTestUser()

        // When & Then
        getInviteCandidates(admin, organization, keyword = "사용자-")
            .statusCode(HttpStatus.OK.value())
            .body("data.user.id", containsInAnyOrder(admin.id.toString(), pendingInvitee.id.toString(), invitableUser.id.toString()))
            .body("data.find { it.user.id == '${admin.id}' }.state", equalTo("ALREADY_MEMBER"))
            .body("data.find { it.user.id == '${pendingInvitee.id}' }.state", equalTo("ALREADY_INVITED"))
            .body("data.find { it.user.id == '${invitableUser.id}' }.state", equalTo("INVITABLE"))
    }

    @Test
    @DisplayName("초대 후보마다 그 사람의 ID·이름·아이디·프로필 이미지가 user에 담긴다")
    fun getInviteCandidates_returnsUserSummary() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val candidate = userRepository.saveTestUser(name = "솔로메이커", handle = "solo.maker")

        // When & Then
        getInviteCandidates(admin, organization, keyword = "솔로메이커")
            .statusCode(HttpStatus.OK.value())
            .body("data.user", contains(userSummaryBodyOf(candidate)))
    }

    @Test
    @DisplayName("사진이 없는 초대 후보의 프로필 이미지는 기본 이미지가 아니라 null이다")
    fun getInviteCandidates_candidateWithoutImage_returnsNullProfileImageUrl() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val candidate = userRepository.saveTestUser(profileImageUrl = "")

        // When & Then
        getInviteCandidates(admin, organization, keyword = candidate.name)
            .statusCode(HttpStatus.OK.value())
            .body("data[0].user", hasEntry<String, Any?>("profileImageUrl", null))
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
        expiresAt: Instant = Instant.now().plus(INVITE_VALID_DURATION).truncatedTo(ChronoUnit.SECONDS),
        status: OrganizationInviteStatus = OrganizationInviteStatus.PENDING,
    ): OrganizationInvite =
        organizationInviteRepository.save(
            OrganizationInvite(
                organization = organization,
                invitee = invitee,
                inviter = inviter,
                role = OrganizationRole.MEMBER,
                expiresAt = expiresAt,
                status = status,
            ),
        )

    private fun findInvites(
        organization: Organization,
        status: OrganizationInviteStatus,
    ): List<OrganizationInvite> = organizationInviteRepository.findAllByOrganizationIdAndStatus(organization.id!!, status)

    private fun createInvites(
        requester: User,
        organization: Organization,
        invitees: List<User>,
        role: OrganizationRole,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(mapOf("inviteeUserIds" to invitees.map { it.id }, "role" to role.name))
            .`when`()
            .post("/api/organizations/{organizationId}/invites", organization.id)
            .then()

    private fun getPendingInvites(
        requester: User,
        organization: Organization,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .get("/api/organizations/{organizationId}/invites", organization.id)
            .then()

    private fun getInviteCandidates(
        requester: User,
        organization: Organization,
        keyword: String,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .queryParam("name", keyword)
            .`when`()
            .get("/api/organizations/{organizationId}/invite-candidates", organization.id)
            .then()

    private fun getNotifications(recipient: User): ValidatableResponse =
        jwtTokenProvider.requestAs(recipient)
            .header("Accept-Language", "ko")
            .`when`()
            .get("/api/notifications")
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun cancelInvite(
        requester: User,
        organization: Organization,
        invite: OrganizationInvite,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .delete("/api/organizations/{organizationId}/invites/{inviteId}", organization.id, invite.id)
            .then()

    companion object {
        private val INVITE_VALID_DURATION: Duration = Duration.ofDays(7)
    }
}
