package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationInviteRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationJoinRequestRepository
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
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Duration
import java.time.Instant
import java.util.UUID

@DisplayName("조직 가입 요청 보내기·취소·관리자 목록·승인·거절 통합 테스트")
class OrganizationJoinRequestIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var organizationJoinRequestRepository: OrganizationJoinRequestRepository

    @Autowired
    private lateinit var organizationInviteRepository: OrganizationInviteRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("비멤버가 가입을 요청하면 메시지와 함께 대기 요청이 저장되고 조직 프로필에 PENDING으로 보인다")
    fun createJoinRequest_byNonMember_savesPendingRequest() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()

        // When
        createJoinRequest(requester, organization, mapOf("message" to "함께 글을 쓰고 싶어요"))
            .statusCode(HttpStatus.CREATED.value())

        // Then
        val joinRequest = findPendingJoinRequest(organization, requester)
        assertThat(joinRequest?.message).isEqualTo("함께 글을 쓰고 싶어요")
        getOrganization(requester, organization)
            .body("data.isAcceptingJoinRequests", equalTo(true))
            .body("data.viewerJoinRequestStatus", equalTo("PENDING"))
        getOrganization(null, organization).body("data.viewerJoinRequestStatus", nullValue())
    }

    @Test
    @DisplayName("본문 없이 가입을 요청하면 메시지 없이 대기 요청이 저장된다")
    fun createJoinRequest_withoutBody_savesRequestWithoutMessage() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()

        // When
        createJoinRequest(requester, organization, body = null).statusCode(HttpStatus.CREATED.value())

        // Then
        val joinRequest = findPendingJoinRequest(organization, requester)
        assertThat(joinRequest).isNotNull
        assertThat(joinRequest?.message).isNull()
    }

    @Test
    @DisplayName("이미 멤버인 사용자가 가입을 요청하면 409를 반환하고 요청을 만들지 않는다")
    fun createJoinRequest_byMember_returnsConflict() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When & Then
        createJoinRequest(member, organization)
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ALREADY_MEMBER.getCustomStatusCode()))
        assertThat(findPendingJoinRequest(organization, member)).isNull()
    }

    @Test
    @DisplayName("가입 요청 받기가 꺼진 조직에 요청하면 403을 반환하고 요청을 만들지 않는다")
    fun createJoinRequest_organizationNotAccepting_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        organization.isAcceptingJoinRequests = false
        organizationRepository.save(organization)
        val requester = userRepository.saveTestUser()

        // When & Then
        createJoinRequest(requester, organization)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_ACCEPTING_JOIN_REQUESTS.getCustomStatusCode()))
        assertThat(findPendingJoinRequest(organization, requester)).isNull()
    }

    @Test
    @DisplayName("대기 중인 요청이 있는데 다시 요청하면 409를 반환하고 기존 요청을 그대로 둔다")
    fun createJoinRequest_duplicatePending_returnsConflict() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        val pendingJoinRequest = saveJoinRequest(organization, requester)

        // When & Then
        createJoinRequest(requester, organization)
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_EXISTS.getCustomStatusCode()))
        assertThat(findPendingJoinRequest(organization, requester)?.id).isEqualTo(pendingJoinRequest.id)
    }

    @Test
    @DisplayName("30일이 지난 대기 요청이 있으면 그 요청을 만료로 바꾸고 새 요청을 저장한다")
    fun createJoinRequest_overduePending_expiresAndRequestsAgain() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        val overdueJoinRequest = saveJoinRequest(organization, requester, createdAt = Instant.now().minus(PENDING_VALID_DURATION))
        getOrganization(requester, organization).body("data.viewerJoinRequestStatus", nullValue())

        // When
        createJoinRequest(requester, organization).statusCode(HttpStatus.CREATED.value())

        // Then
        assertThat(organizationJoinRequestRepository.findById(overdueJoinRequest.id!!)?.status)
            .isEqualTo(OrganizationJoinRequestStatus.EXPIRED)
        assertThat(findPendingJoinRequest(organization, requester)?.id).isNotEqualTo(overdueJoinRequest.id)
    }

    @Test
    @DisplayName("내 대기 요청을 취소하면 CANCELED로 바뀌고, 취소할 요청이 없으면 404를 반환한다")
    fun cancelMyJoinRequest_cancelsPendingRequest() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        val joinRequest = saveJoinRequest(organization, requester)

        // When
        cancelMyJoinRequest(requester, organization).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(organizationJoinRequestRepository.findById(joinRequest.id!!)?.status)
            .isEqualTo(OrganizationJoinRequestStatus.CANCELED)
        getOrganization(requester, organization).body("data.viewerJoinRequestStatus", nullValue())
        cancelMyJoinRequest(requester, organization)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("가입을 요청한 사람이 조직을 조회하면 PENDING과 함께 요청이 저장된 시각을 본다")
    fun getOrganization_withPendingJoinRequest_returnsRequestedAt() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        createJoinRequest(requester, organization).statusCode(HttpStatus.CREATED.value())
        val joinRequest = findPendingJoinRequest(organization, requester)!!

        // When & Then
        getOrganization(requester, organization)
            .body("data.viewerJoinRequestStatus", equalTo("PENDING"))
            .body("data.viewerJoinRequestedAt", equalTo(joinRequest.createdAt.toString()))
    }

    @Test
    @DisplayName("가입 요청을 취소하고 조직을 조회하면 요청 상태와 요청 시각이 모두 null이다")
    fun getOrganization_afterCancelingJoinRequest_returnsNullStatusAndRequestedAt() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        createJoinRequest(requester, organization).statusCode(HttpStatus.CREATED.value())
        cancelMyJoinRequest(requester, organization).statusCode(HttpStatus.NO_CONTENT.value())

        // When & Then
        getOrganization(requester, organization)
            .body("data", hasEntry<String, Any?>("viewerJoinRequestStatus", null))
            .body("data", hasEntry<String, Any?>("viewerJoinRequestedAt", null))
    }

    @Test
    @DisplayName("30일이 지난 가입 요청만 있으면 조직을 조회할 때 요청 상태와 요청 시각이 모두 null이다")
    fun getOrganization_withOverdueJoinRequest_returnsNullStatusAndRequestedAt() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        saveJoinRequest(organization, requester, createdAt = Instant.now().minus(PENDING_VALID_DURATION))

        // When & Then
        getOrganization(requester, organization)
            .body("data", hasEntry<String, Any?>("viewerJoinRequestStatus", null))
            .body("data", hasEntry<String, Any?>("viewerJoinRequestedAt", null))
    }

    @Test
    @DisplayName("로그인하지 않고 조직을 조회하면 다른 사람의 대기 요청이 있어도 요청 시각은 null이다")
    fun getOrganization_withoutLogin_returnsNullRequestedAt() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        saveJoinRequest(organization, userRepository.saveTestUser())

        // When & Then
        getOrganization(null, organization)
            .body("data", hasEntry<String, Any?>("viewerJoinRequestedAt", null))
    }

    @Test
    @DisplayName("관리자는 30일 안의 대기 요청만 최근 요청부터 보고, 취소되거나 기한이 지난 요청은 보지 않는다")
    fun getPendingJoinRequests_byAdmin_returnsRecentPendingRequests() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val olderRequester = userRepository.saveTestUser()
        val newerRequester = userRepository.saveTestUser()
        val now = Instant.now()
        saveJoinRequest(organization, olderRequester, createdAt = now.minus(Duration.ofDays(2)), message = "안녕하세요")
        saveJoinRequest(organization, newerRequester, createdAt = now.minus(Duration.ofDays(1)))
        saveJoinRequest(organization, userRepository.saveTestUser(), createdAt = now.minus(PENDING_VALID_DURATION))
        saveJoinRequest(organization, userRepository.saveTestUser(), status = OrganizationJoinRequestStatus.CANCELED)

        // When & Then
        getPendingJoinRequests(admin, organization)
            .statusCode(HttpStatus.OK.value())
            .body("data.requester.id", contains(newerRequester.id.toString(), olderRequester.id.toString()))
            .body("data.requester.name", contains(newerRequester.name, olderRequester.name))
            .body("data.message", contains(null, "안녕하세요"))
    }

    @Test
    @DisplayName("가입 요청마다 요청한 사람의 ID·이름·아이디·프로필 이미지가 requester에 담긴다")
    fun getPendingJoinRequests_returnsRequesterSummary() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val requester = userRepository.saveTestUser(name = "데브옵스리", handle = "devops.lee")
        saveJoinRequest(organization, requester)

        // When & Then
        getPendingJoinRequests(admin, organization)
            .statusCode(HttpStatus.OK.value())
            .body("data.requester", contains(userSummaryBodyOf(requester)))
    }

    @Test
    @DisplayName("사진이 없는 사람이 가입을 요청하면 프로필 이미지는 기본 이미지가 아니라 null이다")
    fun getPendingJoinRequests_requesterWithoutImage_returnsNullProfileImageUrl() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        saveJoinRequest(organization, userRepository.saveTestUser(profileImageUrl = ""))

        // When & Then
        getPendingJoinRequests(admin, organization)
            .statusCode(HttpStatus.OK.value())
            .body("data[0].requester", hasEntry<String, Any?>("profileImageUrl", null))
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 가입 요청 목록을 보면 403을 반환한다")
    fun getPendingJoinRequests_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        saveJoinRequest(organization, userRepository.saveTestUser())

        // When & Then
        getPendingJoinRequests(member, organization)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
    }

    @Test
    @DisplayName("조직을 만들거나 수정할 때 가입 요청 받기 설정을 정하고, 수정에서 생략하면 바꾸지 않는다")
    fun createAndUpdateOrganization_setsAcceptingJoinRequests() {
        // Given
        val creator = userRepository.saveTestUser()

        // When
        val organizationId =
            jwtTokenProvider.requestAs(creator)
                .contentType(ContentType.JSON)
                .body(mapOf("name" to "가입요청조직", "isAcceptingJoinRequests" to false))
                .`when`()
                .post("/api/organizations")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")

        // Then
        val organization = organizationRepository.findById(UUID.fromString(organizationId)).orElseThrow()
        assertThat(organization.isAcceptingJoinRequests).isFalse()
        updateOrganization(creator, organization, mapOf("description" to "소개")).statusCode(HttpStatus.OK.value())
        getOrganization(null, organization).body("data.isAcceptingJoinRequests", equalTo(false))
        updateOrganization(creator, organization, mapOf("isAcceptingJoinRequests" to true)).statusCode(HttpStatus.OK.value())
        getOrganization(null, organization).body("data.isAcceptingJoinRequests", equalTo(true))
    }

    @Test
    @DisplayName("가입을 요청하면 조직 관리자 모두에게 요청한 사람과 조직 이름이 담긴 알림이 가고 관리자가 아닌 멤버에게는 가지 않는다")
    fun createJoinRequest_notifiesAllAdmins() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val firstAdmin = saveMember(organization, OrganizationRole.ADMIN)
        val secondAdmin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val requester = userRepository.saveTestUser()

        // When
        createJoinRequest(requester, organization).statusCode(HttpStatus.CREATED.value())

        // Then
        val joinRequestedPayloadHtml =
            "<div><span><strong>${requester.name}</strong>님이 <strong>${organization.name}</strong> 조직에 가입을 요청했습니다.</span></div>"
        listOf(firstAdmin, secondAdmin).forEach { admin ->
            getNotifications(admin)
                .body("data.content", hasSize<Any>(1))
                .body("data.content[0].type", equalTo("ORGANIZATION_JOIN_REQUESTED"))
                .body("data.content[0].payloadHtml", equalTo(joinRequestedPayloadHtml))
                .body("data.content[0].arguments.targetId", contains(requester.id.toString(), organization.id.toString()))
        }
        getNotifications(member).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("관리자가 승인하면 요청한 사람이 MEMBER로 등록되고 승인 알림을 받으며, 처리된 요청을 다시 승인·거절하면 409를 반환한다")
    fun approveJoinRequest_registersMemberAndNotifiesRequester() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val requester = userRepository.saveTestUser()
        val joinRequest = saveJoinRequest(organization, requester)

        // When
        resolveJoinRequest(admin, organization, joinRequest, "approve").statusCode(HttpStatus.OK.value())

        // Then
        val member = organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, requester.id!!)
        assertThat(member?.role).isEqualTo(OrganizationRole.MEMBER)
        val approvedJoinRequest = organizationJoinRequestRepository.findById(joinRequest.id!!)!!
        assertThat(approvedJoinRequest.status).isEqualTo(OrganizationJoinRequestStatus.APPROVED)
        assertThat(approvedJoinRequest.resolver?.id).isEqualTo(admin.id)
        assertThat(approvedJoinRequest.resolvedAt).isNotNull()
        val joinApprovedPayloadHtml =
            "<div><span><strong>${admin.name}</strong>님이 회원님의 <strong>${organization.name}</strong> 조직 가입 요청을 승인했습니다.</span></div>"
        getNotifications(requester)
            .body("data.content", hasSize<Any>(1))
            .body("data.content[0].type", equalTo("ORGANIZATION_JOIN_APPROVED"))
            .body("data.content[0].payloadHtml", equalTo(joinApprovedPayloadHtml))
            .body("data.content[0].arguments.targetId", contains(admin.id.toString(), organization.id.toString()))
        listOf("approve", "reject").forEach { action ->
            resolveJoinRequest(admin, organization, joinRequest, action)
                .statusCode(HttpStatus.CONFLICT.value())
                .body("status", equalTo(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_RESOLVED.getCustomStatusCode()))
        }
    }

    @Test
    @DisplayName("관리자가 거절하면 요청은 거절 상태가 되고 멤버로 등록하지 않으며 요청한 사람에게 알리지 않는다")
    fun rejectJoinRequest_rejectsWithoutNotification() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val requester = userRepository.saveTestUser()
        val joinRequest = saveJoinRequest(organization, requester)

        // When
        resolveJoinRequest(admin, organization, joinRequest, "reject").statusCode(HttpStatus.OK.value())

        // Then
        val rejectedJoinRequest = organizationJoinRequestRepository.findById(joinRequest.id!!)!!
        assertThat(rejectedJoinRequest.status).isEqualTo(OrganizationJoinRequestStatus.REJECTED)
        assertThat(rejectedJoinRequest.resolver?.id).isEqualTo(admin.id)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, requester.id!!)).isNull()
        getNotifications(requester).body("data.content", hasSize<Any>(0))
        resolveJoinRequest(admin, organization, joinRequest, "reject")
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_RESOLVED.getCustomStatusCode()))
    }

    @Test
    @DisplayName("관리자가 아닌 멤버가 승인하면 403을 반환하고 요청은 대기 중으로 남는다")
    fun approveJoinRequest_byNonAdmin_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val requester = userRepository.saveTestUser()
        val joinRequest = saveJoinRequest(organization, requester)

        // When & Then
        resolveJoinRequest(member, organization, joinRequest, "approve")
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(findPendingJoinRequest(organization, requester)?.id).isEqualTo(joinRequest.id)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, requester.id!!)).isNull()
    }

    @Test
    @DisplayName("다른 조직의 요청, 취소된 요청, 처리 기한이 지난 요청을 승인하면 404를 반환한다")
    fun approveJoinRequest_notPendingInOrganization_returnsNotFound() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른조직")
        val otherOrganizationJoinRequest = saveJoinRequest(otherOrganization, userRepository.saveTestUser())
        val canceledJoinRequest =
            saveJoinRequest(organization, userRepository.saveTestUser(), status = OrganizationJoinRequestStatus.CANCELED)
        val overdueJoinRequest =
            saveJoinRequest(organization, userRepository.saveTestUser(), createdAt = Instant.now().minus(PENDING_VALID_DURATION))

        // When & Then
        listOf(otherOrganizationJoinRequest, canceledJoinRequest, overdueJoinRequest).forEach { joinRequest ->
            resolveJoinRequest(admin, organization, joinRequest, "approve")
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND.getCustomStatusCode()))
        }
    }

    @Test
    @DisplayName("이미 멤버인 사용자의 요청을 승인하면 역할을 바꾸지 않고 요청만 승인으로 정리하며 알리지 않는다")
    fun approveJoinRequest_requesterAlreadyMember_resolvesRequestOnly() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val existingAdmin = saveMember(organization, OrganizationRole.ADMIN)
        val joinRequest = saveJoinRequest(organization, existingAdmin)

        // When
        resolveJoinRequest(admin, organization, joinRequest, "approve").statusCode(HttpStatus.OK.value())

        // Then
        assertThat(organizationJoinRequestRepository.findById(joinRequest.id!!)?.status).isEqualTo(OrganizationJoinRequestStatus.APPROVED)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, existingAdmin.id!!)?.role)
            .isEqualTo(OrganizationRole.ADMIN)
        getNotifications(existingAdmin).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("승인으로 멤버가 되면 그 사용자의 대기 초대가 취소되어, 남은 초대를 수락해도 멤버 중복 등록(500) 없이 404를 반환한다")
    fun approveJoinRequest_cancelsPendingInviteOfRequester() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val requester = userRepository.saveTestUser()
        val joinRequest = saveJoinRequest(organization, requester)
        val invite = saveInvite(organization, invitee = requester, inviter = admin)

        // When
        resolveJoinRequest(admin, organization, joinRequest, "approve").statusCode(HttpStatus.OK.value())

        // Then
        acceptInvite(requester, invite)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND.getCustomStatusCode()))
        assertThat(organizationInviteRepository.findById(invite.id!!)?.status).isEqualTo(OrganizationInviteStatus.CANCELED)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, requester.id!!)?.role)
            .isEqualTo(OrganizationRole.MEMBER)
    }

    @Test
    @DisplayName("초대 수락으로 멤버가 되면 그 사용자의 대기 가입 요청이 취소되어, 관리자가 그 요청을 승인하면 404를 반환한다")
    fun acceptInvite_cancelsPendingJoinRequestOfInvitee() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val invitee = userRepository.saveTestUser()
        val joinRequest = saveJoinRequest(organization, invitee)
        val invite = saveInvite(organization, invitee = invitee, inviter = admin, role = OrganizationRole.ADMIN)

        // When
        acceptInvite(invitee, invite).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(organizationJoinRequestRepository.findById(joinRequest.id!!)?.status).isEqualTo(OrganizationJoinRequestStatus.CANCELED)
        getPendingJoinRequests(admin, organization).body("data", hasSize<Any>(0))
        resolveJoinRequest(admin, organization, joinRequest, "approve")
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND.getCustomStatusCode()))
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, invitee.id!!)?.role)
            .isEqualTo(OrganizationRole.ADMIN)
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization = organization, user = user, role = role)
        return user
    }

    private fun saveJoinRequest(
        organization: Organization,
        requester: User,
        createdAt: Instant = Instant.now(),
        message: String? = null,
        status: OrganizationJoinRequestStatus = OrganizationJoinRequestStatus.PENDING,
    ): OrganizationJoinRequest =
        organizationJoinRequestRepository.save(
            OrganizationJoinRequest(organization = organization, requester = requester, message = message, status = status).apply {
                this.createdAt = createdAt
            },
        )

    private fun findPendingJoinRequest(
        organization: Organization,
        requester: User,
    ): OrganizationJoinRequest? =
        organizationJoinRequestRepository.findPendingByOrganizationIdAndRequesterUserId(organization.id!!, requester.id!!)

    private fun createJoinRequest(
        requester: User,
        organization: Organization,
        body: Map<String, Any?>? = emptyMap(),
    ): ValidatableResponse {
        // 본문을 생략한 요청도 JSON 요청으로 보내 본문이 없을 때의 처리만 확인한다.
        val request = jwtTokenProvider.requestAs(requester).contentType(ContentType.JSON)
        if (body != null) {
            request.body(body)
        }
        return request.`when`()
            .post("/api/organizations/{organizationId}/join-requests", organization.id)
            .then()
    }

    private fun cancelMyJoinRequest(
        requester: User,
        organization: Organization,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .delete("/api/organizations/{organizationId}/join-requests/me", organization.id)
            .then()

    private fun getPendingJoinRequests(
        requester: User,
        organization: Organization,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .get("/api/organizations/{organizationId}/join-requests", organization.id)
            .then()

    private fun saveInvite(
        organization: Organization,
        invitee: User,
        inviter: User,
        role: OrganizationRole = OrganizationRole.MEMBER,
    ): OrganizationInvite =
        organizationInviteRepository.save(
            OrganizationInvite(
                organization = organization,
                invitee = invitee,
                inviter = inviter,
                role = role,
                expiresAt = Instant.now().plus(Duration.ofDays(7)),
            ),
        )

    private fun resolveJoinRequest(
        admin: User,
        organization: Organization,
        joinRequest: OrganizationJoinRequest,
        action: String,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(admin)
            .`when`()
            .post("/api/organizations/{organizationId}/join-requests/{joinRequestId}/$action", organization.id, joinRequest.id)
            .then()

    private fun acceptInvite(
        invitee: User,
        invite: OrganizationInvite,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(invitee)
            .`when`()
            .post("/api/organization-invites/{inviteId}/accept", invite.id)
            .then()

    private fun getNotifications(recipient: User): ValidatableResponse =
        jwtTokenProvider.requestAs(recipient)
            .header("Accept-Language", "ko")
            .`when`()
            .get("/api/notifications")
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun getOrganization(
        viewer: User?,
        organization: Organization,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer)
            .`when`()
            .get("/open-api/organizations/{organizationId}", organization.id)
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun updateOrganization(
        requester: User,
        organization: Organization,
        body: Map<String, Any?>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .patch("/api/organizations/{organizationId}", organization.id)
            .then()

    companion object {
        private val PENDING_VALID_DURATION: Duration = OrganizationJoinRequest.PENDING_VALID_DURATION
    }
}
