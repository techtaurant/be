package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

@DisplayName("조직 가입 요청 저장소 통합 테스트")
class OrganizationJoinRequestJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationJoinRequestRepository: OrganizationJoinRequestRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("저장한 요청을 처리 결과와 함께 다시 저장하면 UUIDv7 식별자와 요청 정보는 유지되고 처리 결과가 반영된다")
    fun savedJoinRequestIsFoundAndResolutionIsUpdated() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        val resolver = userRepository.saveTestUser()
        val savedJoinRequest = organizationJoinRequestRepository.save(newJoinRequest(organization, requester, message = "함께하고 싶어요"))
        val pendingJoinRequest = organizationJoinRequestRepository.findById(savedJoinRequest.id!!)!!
        val resolvedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
        pendingJoinRequest.status = OrganizationJoinRequestStatus.APPROVED
        pendingJoinRequest.resolver = resolver
        pendingJoinRequest.resolvedAt = resolvedAt

        // When
        organizationJoinRequestRepository.save(pendingJoinRequest)

        // Then
        val resolvedJoinRequest = organizationJoinRequestRepository.findById(savedJoinRequest.id!!)!!
        assertThat(resolvedJoinRequest.id!!.version()).isEqualTo(7)
        assertThat(resolvedJoinRequest.organization.id).isEqualTo(organization.id)
        assertThat(resolvedJoinRequest.requester.id).isEqualTo(requester.id)
        assertThat(resolvedJoinRequest.message).isEqualTo("함께하고 싶어요")
        assertThat(resolvedJoinRequest.status).isEqualTo(OrganizationJoinRequestStatus.APPROVED)
        assertThat(resolvedJoinRequest.resolver!!.id).isEqualTo(resolver.id)
        assertThat(resolvedJoinRequest.resolvedAt).isEqualTo(resolvedAt)
    }

    @Test
    @DisplayName("같은 조직·사용자에 대기 중인 요청이 있으면 대기 요청을 하나 더 저장할 수 없다")
    fun secondPendingJoinRequestForSameOrganizationAndRequesterIsRejected() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        organizationJoinRequestRepository.save(newJoinRequest(organization, requester))

        // When & Then
        assertThatThrownBy { organizationJoinRequestRepository.save(newJoinRequest(organization, requester)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uk_organization_join_requests_organization_id_requester_user_id")
    }

    @Test
    @DisplayName("이전 요청이 대기 상태가 아니면 같은 조직·사용자에 새 대기 요청을 저장할 수 있다")
    fun newPendingJoinRequestIsSavedAfterPreviousRequestIsProcessed() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val requester = userRepository.saveTestUser()
        val canceledJoinRequest = organizationJoinRequestRepository.save(newJoinRequest(organization, requester))
        canceledJoinRequest.status = OrganizationJoinRequestStatus.CANCELED
        organizationJoinRequestRepository.save(canceledJoinRequest)

        // When
        val newJoinRequest = organizationJoinRequestRepository.save(newJoinRequest(organization, requester))

        // Then
        assertThat(organizationJoinRequestRepository.findById(newJoinRequest.id!!)!!.status)
            .isEqualTo(OrganizationJoinRequestStatus.PENDING)
    }

    @Test
    @DisplayName("조직의 대기 요청 목록은 30일이 지났거나 처리된 요청과 다른 조직 요청을 빼고 최근 요청부터 돌려준다")
    fun pendingJoinRequestsExcludeStaleAndProcessedRequests() {
        // Given
        val organization = organizationRepository.saveTestOrganization("테크식당")
        val otherOrganization = organizationRepository.saveTestOrganization("다른 조직")
        val now = Instant.now()
        val olderJoinRequest =
            organizationJoinRequestRepository.save(
                newJoinRequest(organization, userRepository.saveTestUser(), createdAt = now.minus(Duration.ofDays(29))),
            )
        val newerJoinRequest =
            organizationJoinRequestRepository.save(
                newJoinRequest(organization, userRepository.saveTestUser(), createdAt = now.minus(Duration.ofDays(1))),
            )
        organizationJoinRequestRepository.save(
            newJoinRequest(organization, userRepository.saveTestUser(), createdAt = now.minus(Duration.ofDays(31))),
        )
        organizationJoinRequestRepository.save(
            newJoinRequest(organization, userRepository.saveTestUser()).apply { status = OrganizationJoinRequestStatus.REJECTED },
        )
        organizationJoinRequestRepository.save(newJoinRequest(otherOrganization, userRepository.saveTestUser()))

        // When
        val pendingJoinRequests = organizationJoinRequestRepository.findAllPendingByOrganizationId(organization.id!!, now)

        // Then
        assertThat(pendingJoinRequests.map { it.id }).containsExactly(newerJoinRequest.id, olderJoinRequest.id)
    }

    private fun newJoinRequest(
        organization: Organization,
        requester: User,
        message: String? = null,
        createdAt: Instant = Instant.now(),
    ): OrganizationJoinRequest =
        OrganizationJoinRequest(organization = organization, requester = requester, message = message)
            .apply { this.createdAt = createdAt }
}
