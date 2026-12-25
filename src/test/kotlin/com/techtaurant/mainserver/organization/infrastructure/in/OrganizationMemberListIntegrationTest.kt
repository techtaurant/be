package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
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
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.everyItem
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

@DisplayName("조직 멤버 목록 통합 테스트")
class OrganizationMemberListIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("멤버 목록은 가입일 오름차순이고 각 멤버의 이름·프로필 이미지·역할·가입 시각과 글 수 0이 나온다")
    fun getMembers_returnsMembersInJoinedOrder() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = userRepository.saveTestUser()
        val secondJoiner = userRepository.saveTestUser()
        val lastJoiner = userRepository.saveTestUser()
        val viewer = userRepository.saveTestUser()
        val adminJoinedAt = Instant.parse("2026-01-01T00:00:00Z")
        val secondJoinedAt = adminJoinedAt.plusSeconds(10)
        val lastJoinedAt = adminJoinedAt.plusSeconds(20)
        organizationMemberRepository.saveTestMember(
            organization = organization,
            user = lastJoiner,
            role = OrganizationRole.MEMBER,
            joinedAt = lastJoinedAt,
        )
        organizationMemberRepository.saveTestMember(
            organization = organization,
            user = admin,
            role = OrganizationRole.ADMIN,
            joinedAt = adminJoinedAt,
        )
        organizationMemberRepository.saveTestMember(
            organization = organization,
            user = secondJoiner,
            role = OrganizationRole.MEMBER,
            joinedAt = secondJoinedAt,
        )

        // When & Then
        getMembers(requireNotNull(organization.id), viewer = viewer)
            .statusCode(HttpStatus.OK.value())
            .body("data.userId", contains(admin.id.toString(), secondJoiner.id.toString(), lastJoiner.id.toString()))
            .body("data.joinedAt", contains(adminJoinedAt.toString(), secondJoinedAt.toString(), lastJoinedAt.toString()))
            .body("data.name", contains(admin.name, secondJoiner.name, lastJoiner.name))
            .body("data[0].profileImageUrl", equalTo(admin.profileImageUrl))
            .body("data[0].role", equalTo(OrganizationRole.ADMIN.name))
            .body("data[1].role", equalTo(OrganizationRole.MEMBER.name))
            .body("data.postCount", everyItem(equalTo(0)))
    }

    @Test
    @DisplayName("같은 시각에 가입한 멤버는 멤버 ID 오름차순으로 나온다")
    fun getMembers_sameJoinedAt_returnsMembersInMemberIdOrder() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val joinedAt = Instant.parse("2026-01-01T00:00:00Z")
        val higherIdUser = userRepository.saveTestUser()
        val lowerIdUser = userRepository.saveTestUser()
        // PostgreSQL의 uuid 정렬과 같은 순서가 되도록 소문자 16진수 문자열로 정렬하고, 저장 순서와 ID 순서가 반대가 되게 ID가 큰 멤버를 먼저 저장한다.
        val (lowerMemberId, higherMemberId) = List(2) { UUID.randomUUID() }.sortedBy { it.toString() }
        organizationMemberRepository.saveTestMember(
            organization = organization,
            user = higherIdUser,
            role = OrganizationRole.MEMBER,
            joinedAt = joinedAt,
            memberId = higherMemberId,
        )
        organizationMemberRepository.saveTestMember(
            organization = organization,
            user = lowerIdUser,
            role = OrganizationRole.MEMBER,
            joinedAt = joinedAt,
            memberId = lowerMemberId,
        )

        // When & Then
        getMembers(requireNotNull(organization.id), viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.userId", contains(lowerIdUser.id.toString(), higherIdUser.id.toString()))
    }

    @Test
    @DisplayName("다른 조직의 멤버는 목록에 나오지 않는다")
    fun getMembers_otherOrganizationMember_isNotListed() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른 조직")
        val memberUser = userRepository.saveTestUser()
        val otherUser = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization = organization, user = memberUser, role = OrganizationRole.ADMIN)
        organizationMemberRepository.saveTestMember(organization = otherOrganization, user = otherUser, role = OrganizationRole.ADMIN)

        // When & Then
        getMembers(requireNotNull(organization.id), viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.userId", contains(memberUser.id.toString()))
    }

    @Test
    @DisplayName("없는 조직의 멤버 목록을 조회하면 404를 반환한다")
    fun getMembers_missingOrganization_returnsNotFound() {
        // When & Then
        getMembers(UUID.randomUUID(), viewer = null)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    private fun getMembers(
        organizationId: UUID,
        viewer: User?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer)
            .`when`()
            .get("/open-api/organizations/{organizationId}/members", organizationId)
            .then()
}
