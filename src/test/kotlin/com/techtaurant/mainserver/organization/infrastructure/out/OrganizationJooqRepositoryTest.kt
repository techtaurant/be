package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.saveTestAttachment
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import java.time.Instant

@DisplayName("조직 저장소 통합 테스트")
class OrganizationJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Test
    @DisplayName("저장한 조직은 UUIDv7 식별자와 입력한 값으로 조회되고 기본으로 가입 요청을 받는다")
    fun savedOrganizationIsFoundWithStoredValues() {
        // Given
        val logoAttachmentId = attachmentRepository.saveTestAttachment().id

        // When
        val savedOrganization =
            organizationRepository.save(
                Organization(
                    name = "Techtaurant",
                    description = "기술 블로그 팀",
                    logoAttachmentId = logoAttachmentId,
                ),
            )

        // Then
        val foundOrganization = organizationRepository.findById(savedOrganization.id!!).orElseThrow()
        assertThat(foundOrganization.id!!.version()).isEqualTo(7)
        assertThat(foundOrganization.name).isEqualTo("Techtaurant")
        assertThat(foundOrganization.description).isEqualTo("기술 블로그 팀")
        assertThat(foundOrganization.logoAttachmentId).isEqualTo(logoAttachmentId)
        assertThat(foundOrganization.isAcceptingJoinRequests).isTrue()
    }

    @Test
    @DisplayName("저장한 조직을 다시 저장하면 변경값을 반영하고 생성 시각은 유지한다")
    fun savingExistingOrganizationUpdatesValuesAndKeepsCreatedAt() {
        // Given
        val savedOrganization = organizationRepository.save(newOrganization(name = "Techtaurant"))
        val organization = organizationRepository.findById(savedOrganization.id!!).orElseThrow()
        val originalCreatedAt = organization.createdAt
        val originalUpdatedAt = organization.updatedAt
        val logoAttachmentId = attachmentRepository.saveTestAttachment().id
        organization.name = "Techtaurant Engineering"
        organization.description = "바뀐 소개"
        organization.logoAttachmentId = logoAttachmentId
        organization.isAcceptingJoinRequests = false
        organization.createdAt = Instant.EPOCH

        // When
        val resavedOrganization = organizationRepository.save(organization)

        // Then
        val updatedOrganization = organizationRepository.findById(organization.id!!).orElseThrow()
        assertThat(updatedOrganization.name).isEqualTo("Techtaurant Engineering")
        assertThat(updatedOrganization.description).isEqualTo("바뀐 소개")
        assertThat(updatedOrganization.logoAttachmentId).isEqualTo(logoAttachmentId)
        assertThat(updatedOrganization.isAcceptingJoinRequests).isFalse()
        assertThat(resavedOrganization.createdAt).isEqualTo(originalCreatedAt)
        assertThat(updatedOrganization.createdAt).isEqualTo(originalCreatedAt)
        assertThat(updatedOrganization.updatedAt).isAfter(originalUpdatedAt)
    }

    @Test
    @DisplayName("대소문자만 다른 조직 이름은 저장할 수 없다")
    fun organizationNameDifferingOnlyInCaseIsRejected() {
        // Given
        organizationRepository.save(newOrganization(name = "Foo"))

        // When & Then
        assertThatThrownBy { organizationRepository.save(newOrganization(name = "foo")) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uk_organizations_name_lower")
    }

    @Test
    @DisplayName("로고 첨부를 지우면 조직의 로고 ID가 비워진다")
    fun deletingLogoAttachmentClearsOrganizationLogo() {
        // Given
        val logoAttachment = attachmentRepository.saveTestAttachment()
        val organization =
            organizationRepository.save(Organization(name = "Techtaurant", description = null, logoAttachmentId = logoAttachment.id))

        // When
        attachmentRepository.deleteAll(listOf(logoAttachment))

        // Then
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().logoAttachmentId).isNull()
    }

    private fun newOrganization(name: String): Organization = Organization(name = name, description = null, logoAttachmentId = null)
}
