package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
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
import java.time.Instant
import java.util.UUID

@DisplayName("조직 저장소 통합 테스트")
class OrganizationRepositoryCustomImplTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("저장한 조직은 UUIDv7 식별자와 입력한 값으로 조회된다")
    fun savedOrganizationIsFoundWithStoredValues() {
        // Given
        val creator = saveCreator()
        val logoAttachmentId = UUID.randomUUID()

        // When
        val savedOrganization =
            organizationRepository.save(
                Organization(
                    name = "Techtaurant",
                    description = "기술 블로그 팀",
                    logoAttachmentId = logoAttachmentId,
                    creator = creator,
                ),
            )

        // Then
        val foundOrganization = organizationRepository.findById(savedOrganization.id!!).orElseThrow()
        assertThat(foundOrganization.id!!.version()).isEqualTo(7)
        assertThat(foundOrganization.name).isEqualTo("Techtaurant")
        assertThat(foundOrganization.description).isEqualTo("기술 블로그 팀")
        assertThat(foundOrganization.logoAttachmentId).isEqualTo(logoAttachmentId)
        assertThat(foundOrganization.creator.id).isEqualTo(creator.id)
    }

    @Test
    @DisplayName("저장한 조직을 다시 저장하면 변경값을 반영하고 생성 시각은 유지한다")
    fun savingExistingOrganizationUpdatesValuesAndKeepsCreatedAt() {
        // Given
        val savedOrganization = organizationRepository.save(newOrganization(name = "Techtaurant", creator = saveCreator()))
        val organization = organizationRepository.findById(savedOrganization.id!!).orElseThrow()
        val originalCreatedAt = organization.createdAt
        val originalUpdatedAt = organization.updatedAt
        val logoAttachmentId = UUID.randomUUID()
        organization.name = "Techtaurant Engineering"
        organization.description = "바뀐 소개"
        organization.logoAttachmentId = logoAttachmentId
        organization.createdAt = Instant.EPOCH

        // When
        val resavedOrganization = organizationRepository.save(organization)

        // Then
        val updatedOrganization = organizationRepository.findById(organization.id!!).orElseThrow()
        assertThat(updatedOrganization.name).isEqualTo("Techtaurant Engineering")
        assertThat(updatedOrganization.description).isEqualTo("바뀐 소개")
        assertThat(updatedOrganization.logoAttachmentId).isEqualTo(logoAttachmentId)
        assertThat(resavedOrganization.createdAt).isEqualTo(originalCreatedAt)
        assertThat(updatedOrganization.createdAt).isEqualTo(originalCreatedAt)
        assertThat(updatedOrganization.updatedAt).isAfter(originalUpdatedAt)
    }

    @Test
    @DisplayName("대소문자만 다른 조직 이름은 저장할 수 없다")
    fun organizationNameDifferingOnlyInCaseIsRejected() {
        // Given
        val creator = saveCreator()
        organizationRepository.save(newOrganization(name = "Foo", creator = creator))

        // When & Then
        assertThatThrownBy { organizationRepository.save(newOrganization(name = "foo", creator = creator)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uk_organizations_name_lower")
    }

    private fun newOrganization(
        name: String,
        creator: User,
    ): Organization = Organization(name = name, description = null, logoAttachmentId = null, creator = creator)

    private fun saveCreator(): User =
        userRepository.save(
            User(
                name = "조직 생성자",
                email = "organization-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.SYSTEM,
                identifier = "organization-${UUID.randomUUID()}",
                role = UserRole.USER,
                profileImageUrl = "",
            ),
        )
}
