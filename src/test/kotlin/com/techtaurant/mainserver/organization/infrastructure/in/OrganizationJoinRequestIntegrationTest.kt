package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationJoinRequestRepository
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
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Duration
import java.time.Instant
import java.util.UUID

@DisplayName("조직 가입 요청 보내기·취소·관리자 목록 통합 테스트")
class OrganizationJoinRequestIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var organizationJoinRequestRepository: OrganizationJoinRequestRepository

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
            .body("data.requesterUserId", contains(newerRequester.id.toString(), olderRequester.id.toString()))
            .body("data.requesterName", contains(newerRequester.name, olderRequester.name))
            .body("data.message", contains(null, "안녕하세요"))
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
