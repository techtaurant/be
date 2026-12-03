package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.dto.CreateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.CreateOrganizationResponse
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.normalizeOrganizationName
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationWriteService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val userRepository: UserRepository,
) {
    @Transactional
    fun createOrganization(
        userId: UUID,
        request: CreateOrganizationRequest,
    ): CreateOrganizationResponse {
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 멤버를 등록하기 전에 사용자가 있는지 확인한다.
        val creator = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        val organization =
            saveOrganization(
                Organization(
                    name = normalizeOrganizationName(request.name),
                    description = normalizeDescription(request.description),
                    logoAttachmentId = null,
                ),
            )
        organizationMemberRepository.save(OrganizationMember(organization = organization, user = creator, role = OrganizationRole.ADMIN))

        return CreateOrganizationResponse.from(organization)
    }

    @Transactional
    fun updateOrganization(
        userId: UUID,
        organizationId: UUID,
        request: UpdateOrganizationRequest,
    ) {
        val organization =
            organizationRepository.findById(organizationId).orElseThrow { ApiException(OrganizationStatus.ORGANIZATION_NOT_FOUND) }
        val member = organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, userId)
        if (member?.role != OrganizationRole.ADMIN) {
            throw ApiException(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED)
        }

        if (request.name != null) {
            organization.name = normalizeOrganizationName(request.name)
        }
        if (request.description != null) {
            organization.description = normalizeDescription(request.description)
        }
        saveOrganization(organization)
    }

    private fun saveOrganization(organization: Organization): Organization {
        try {
            return organizationRepository.save(organization)
        } catch (exception: DataIntegrityViolationException) {
            if (isNameUniqueConstraintViolation(exception)) {
                throw ApiException(OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS)
            }
            throw exception
        }
    }

    private fun normalizeDescription(rawDescription: String?): String? = rawDescription?.takeIf { it.isNotBlank() }

    private fun isNameUniqueConstraintViolation(exception: DataIntegrityViolationException): Boolean {
        return generateSequence<Throwable>(exception) { current -> current.cause }
            .mapNotNull { throwable -> throwable.message }
            .any { message -> message.contains(ORGANIZATION_NAME_UNIQUE_CONSTRAINT, ignoreCase = true) }
    }

    companion object {
        private const val ORGANIZATION_NAME_UNIQUE_CONSTRAINT = "uk_organizations_name_lower"
    }
}
