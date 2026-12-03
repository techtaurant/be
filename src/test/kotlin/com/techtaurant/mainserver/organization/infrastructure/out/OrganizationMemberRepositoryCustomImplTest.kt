package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("조직 멤버 저장소 통합 테스트")
class OrganizationMemberRepositoryCustomImplTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("저장한 멤버는 조직과 사용자로 조회하면 UUIDv7 식별자와 역할이 복원된다")
    fun savedMemberIsFoundByOrganizationAndUser() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val user = saveUser()

        // When
        organizationMemberRepository.save(newMember(organization = organization, user = user, role = OrganizationRole.ADMIN))

        // Then
        val foundMember = organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, user.id!!)
        assertThat(foundMember).isNotNull
        assertThat(foundMember!!.id!!.version()).isEqualTo(7)
        assertThat(foundMember.organization.id).isEqualTo(organization.id)
        assertThat(foundMember.user.id).isEqualTo(user.id)
        assertThat(foundMember.role).isEqualTo(OrganizationRole.ADMIN)
    }

    @Test
    @DisplayName("조직과 사용자 조합이 맞는 멤버만 조회된다")
    fun onlyMemberOfTheGivenOrganizationAndUserIsFound() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val otherOrganization = saveOrganization("Other")
        val admin = saveUser()
        val member = saveUser()
        val outsider = saveUser()
        organizationMemberRepository.save(newMember(organization = organization, user = admin, role = OrganizationRole.ADMIN))
        organizationMemberRepository.save(newMember(organization = organization, user = member, role = OrganizationRole.MEMBER))
        organizationMemberRepository.save(newMember(organization = otherOrganization, user = admin, role = OrganizationRole.MEMBER))

        // When & Then
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, admin.id!!)!!.role)
            .isEqualTo(OrganizationRole.ADMIN)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, member.id!!)!!.role)
            .isEqualTo(OrganizationRole.MEMBER)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(otherOrganization.id!!, admin.id!!)!!.role)
            .isEqualTo(OrganizationRole.MEMBER)
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, outsider.id!!)).isNull()
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(otherOrganization.id!!, member.id!!)).isNull()
    }

    @Test
    @DisplayName("같은 조직에 같은 사용자를 다시 넣으면 저장할 수 없다")
    fun sameUserCannotJoinSameOrganizationTwice() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val user = saveUser()
        organizationMemberRepository.save(newMember(organization = organization, user = user, role = OrganizationRole.MEMBER))

        // When & Then
        assertThatThrownBy {
            organizationMemberRepository.save(newMember(organization = organization, user = user, role = OrganizationRole.ADMIN))
        }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uk_organization_members_organization_id_user_id")
    }

    @Test
    @DisplayName("조직의 멤버 목록은 그 조직 멤버만 가입한 순서로 돌려준다")
    fun membersOfOrganizationAreListedInJoinOrder() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val otherOrganization = saveOrganization("Other")
        val laterJoinedUser = saveUser()
        val earlierJoinedUser = saveUser()
        val laterMember = newMember(organization = organization, user = laterJoinedUser, role = OrganizationRole.MEMBER)
        laterMember.createdAt = Instant.parse("2026-01-02T00:00:00Z")
        val earlierMember = newMember(organization = organization, user = earlierJoinedUser, role = OrganizationRole.ADMIN)
        earlierMember.createdAt = Instant.parse("2026-01-01T00:00:00Z")
        organizationMemberRepository.save(laterMember)
        organizationMemberRepository.save(newMember(organization = otherOrganization, user = saveUser(), role = OrganizationRole.ADMIN))
        organizationMemberRepository.save(earlierMember)

        // When
        val members = organizationMemberRepository.findAllByOrganizationId(organization.id!!)

        // Then
        assertThat(members.map { it.user.id }).containsExactly(earlierJoinedUser.id, laterJoinedUser.id)
    }

    @Test
    @DisplayName("관리자 수는 그 조직의 ADMIN만 센다")
    fun adminCountOnlyIncludesAdminsOfTheOrganization() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val otherOrganization = saveOrganization("Other")
        organizationMemberRepository.save(newMember(organization = organization, user = saveUser(), role = OrganizationRole.ADMIN))
        organizationMemberRepository.save(newMember(organization = organization, user = saveUser(), role = OrganizationRole.ADMIN))
        organizationMemberRepository.save(newMember(organization = organization, user = saveUser(), role = OrganizationRole.MEMBER))
        organizationMemberRepository.save(newMember(organization = otherOrganization, user = saveUser(), role = OrganizationRole.ADMIN))

        // When
        val adminCount = organizationMemberRepository.countByOrganizationIdAndRole(organization.id!!, OrganizationRole.ADMIN)

        // Then
        assertThat(adminCount).isEqualTo(2)
    }

    @Test
    @DisplayName("멤버 수는 역할과 상관없이 그 조직의 멤버만 센다")
    fun memberCountIncludesAllRolesOfTheOrganizationOnly() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val otherOrganization = saveOrganization("Other")
        organizationMemberRepository.save(newMember(organization = organization, user = saveUser(), role = OrganizationRole.ADMIN))
        organizationMemberRepository.save(newMember(organization = organization, user = saveUser(), role = OrganizationRole.MEMBER))
        organizationMemberRepository.save(newMember(organization = otherOrganization, user = saveUser(), role = OrganizationRole.MEMBER))

        // When
        val memberCount = organizationMemberRepository.countByOrganizationId(organization.id!!)

        // Then
        assertThat(memberCount).isEqualTo(2)
    }

    @Test
    @DisplayName("멤버가 없는 조직의 멤버 수는 0이다")
    fun memberCountIsZeroWhenOrganizationHasNoMembers() {
        // When
        val memberCount = organizationMemberRepository.countByOrganizationId(UUID.randomUUID())

        // Then
        assertThat(memberCount).isZero()
    }

    @Test
    @DisplayName("저장한 멤버를 다시 저장하면 역할만 바뀌고 반환값과 조회값의 가입 시각이 같다")
    fun savingExistingMemberChangesRoleAndKeepsJoinedAt() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val user = saveUser()
        organizationMemberRepository.save(newMember(organization = organization, user = user, role = OrganizationRole.MEMBER))
        val member = organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, user.id!!)!!
        val originalCreatedAt = member.createdAt
        val originalUpdatedAt = member.updatedAt
        member.role = OrganizationRole.ADMIN
        member.createdAt = Instant.EPOCH

        // When
        val resavedMember = organizationMemberRepository.save(member)

        // Then
        val updatedMember = organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, user.id!!)!!
        assertThat(updatedMember.role).isEqualTo(OrganizationRole.ADMIN)
        assertThat(resavedMember.createdAt).isEqualTo(originalCreatedAt)
        assertThat(updatedMember.createdAt).isEqualTo(originalCreatedAt)
        assertThat(updatedMember.updatedAt).isAfter(originalUpdatedAt)
    }

    @Test
    @DisplayName("사용자를 삭제하면 그 사용자의 멤버십도 삭제된다")
    fun membershipIsDeletedWhenUserIsDeleted() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val user = saveUser()
        organizationMemberRepository.save(newMember(organization = organization, user = user, role = OrganizationRole.ADMIN))

        // When
        userRepository.delete(user)

        // Then
        assertThat(organizationMemberRepository.findAllByOrganizationId(organization.id!!)).isEmpty()
    }

    @Test
    @DisplayName("조직을 삭제하면 그 조직의 멤버십도 삭제된다")
    fun membershipIsDeletedWhenOrganizationIsDeleted() {
        // Given
        val organization = saveOrganization("Techtaurant")
        val user = saveUser()
        organizationMemberRepository.save(newMember(organization = organization, user = user, role = OrganizationRole.ADMIN))

        // When
        jdbcTemplate.update("DELETE FROM organizations WHERE id = ?", organization.id)

        // Then
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organization.id!!, user.id!!)).isNull()
    }

    private fun newMember(
        organization: Organization,
        user: User,
        role: OrganizationRole,
    ): OrganizationMember = OrganizationMember(organization = organization, user = user, role = role)

    private fun saveOrganization(name: String): Organization =
        organizationRepository.save(Organization(name = name, description = null, logoAttachmentId = null))

    private fun saveUser(): User =
        userRepository.save(
            User(
                name = "멤버-${UUID.randomUUID()}",
                email = "member-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.SYSTEM,
                identifier = "member-${UUID.randomUUID()}",
                role = UserRole.USER,
                profileImageUrl = "",
            ),
        )
}
