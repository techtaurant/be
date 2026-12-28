package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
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
import java.time.Instant

@DisplayName("조직 초대 저장소 통합 테스트")
class OrganizationInviteJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationInviteRepository: OrganizationInviteRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("저장한 초대는 식별자로 조회하면 UUIDv7 식별자와 대기 상태, 역할, 만료 시각이 복원된다")
    fun savedInviteIsFoundById() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val invitee = userRepository.saveTestUser()
        val inviter = userRepository.saveTestUser()
        val expiresAt = Instant.parse("2026-12-19T00:00:00Z")

        // When
        val savedInvite =
            organizationInviteRepository.save(
                OrganizationInvite(
                    organization = organization,
                    invitee = invitee,
                    inviter = inviter,
                    role = OrganizationRole.ADMIN,
                    expiresAt = expiresAt,
                ),
            )

        // Then
        val foundInvite = organizationInviteRepository.findById(savedInvite.id!!)!!
        assertThat(foundInvite.id!!.version()).isEqualTo(7)
        assertThat(foundInvite.organization.id).isEqualTo(organization.id)
        assertThat(foundInvite.invitee.id).isEqualTo(invitee.id)
        assertThat(foundInvite.inviter.id).isEqualTo(inviter.id)
        assertThat(foundInvite.role).isEqualTo(OrganizationRole.ADMIN)
        assertThat(foundInvite.status).isEqualTo(OrganizationInviteStatus.PENDING)
        assertThat(foundInvite.expiresAt).isEqualTo(expiresAt)
    }

    @Test
    @DisplayName("같은 조직·사용자에 대기 중인 초대가 있으면 대기 초대를 하나 더 저장할 수 없다")
    fun secondPendingInviteForSameOrganizationAndInviteeIsRejected() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val invitee = userRepository.saveTestUser()
        val inviter = userRepository.saveTestUser()
        organizationInviteRepository.save(newInvite(organization = organization, invitee = invitee, inviter = inviter))

        // When & Then
        assertThatThrownBy {
            organizationInviteRepository.save(newInvite(organization = organization, invitee = invitee, inviter = inviter))
        }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uk_organization_invites_pending_organization_id_invitee_user_id")
    }

    @Test
    @DisplayName("이전 초대가 대기 상태가 아니면 같은 조직·사용자에 새 대기 초대를 저장할 수 있다")
    fun newPendingInviteIsSavedAfterPreviousInviteIsProcessed() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val invitee = userRepository.saveTestUser()
        val inviter = userRepository.saveTestUser()
        val canceledInvite = organizationInviteRepository.save(newInvite(organization = organization, invitee = invitee, inviter = inviter))
        canceledInvite.status = OrganizationInviteStatus.CANCELED
        organizationInviteRepository.save(canceledInvite)

        // When
        val newInvite = organizationInviteRepository.save(newInvite(organization = organization, invitee = invitee, inviter = inviter))

        // Then
        assertThat(organizationInviteRepository.findById(canceledInvite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.CANCELED)
        assertThat(organizationInviteRepository.findById(newInvite.id!!)!!.status).isEqualTo(OrganizationInviteStatus.PENDING)
    }

    @Test
    @DisplayName("조직이나 초대받은 사용자가 다르면 대기 초대를 각각 저장할 수 있다")
    fun pendingInvitesForDifferentOrganizationOrInviteeAreSaved() {
        // Given
        val organization = organizationRepository.saveTestOrganization("테크식당")
        val otherOrganization = organizationRepository.saveTestOrganization("다른 조직")
        val invitee = userRepository.saveTestUser()
        val otherInvitee = userRepository.saveTestUser()
        val inviter = userRepository.saveTestUser()
        organizationInviteRepository.save(newInvite(organization = organization, invitee = invitee, inviter = inviter))

        // When
        val inviteToOtherOrganization =
            organizationInviteRepository.save(newInvite(organization = otherOrganization, invitee = invitee, inviter = inviter))
        val inviteToOtherInvitee =
            organizationInviteRepository.save(newInvite(organization = organization, invitee = otherInvitee, inviter = inviter))

        // Then
        assertThat(organizationInviteRepository.findById(inviteToOtherOrganization.id!!)).isNotNull
        assertThat(organizationInviteRepository.findById(inviteToOtherInvitee.id!!)).isNotNull
    }

    private fun newInvite(
        organization: Organization,
        invitee: User,
        inviter: User,
    ): OrganizationInvite =
        OrganizationInvite(
            organization = organization,
            invitee = invitee,
            inviter = inviter,
            role = OrganizationRole.MEMBER,
            expiresAt = Instant.parse("2026-12-19T00:00:00Z"),
        )
}
