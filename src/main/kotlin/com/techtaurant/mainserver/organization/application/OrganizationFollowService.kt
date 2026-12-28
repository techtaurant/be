package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.application.PostOrganizationResolver
import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationFollowService(
    private val organizationRepository: OrganizationRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val userRepository: UserRepository,
    private val postOrganizationResolver: PostOrganizationResolver,
) {
    @Transactional(readOnly = true)
    fun getFollowedOrganizations(userId: UUID): List<PostOrganizationResponse> {
        val organizationIds = organizationFollowRepository.findOrganizationIdsByUserId(userId)
        val organizationById = postOrganizationResolver.resolveByOrganizationIds(organizationIds)
        return organizationIds.mapNotNull { organizationById[it] }
    }

    @Transactional
    fun follow(
        userId: UUID,
        organizationId: UUID,
    ) {
        val organization = organizationRepository.getOrganization(organizationId)
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 팔로우를 저장하기 전에 사용자가 있는지 확인한다.
        val user = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }

        organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = user))
    }

    @Transactional
    fun unfollow(
        userId: UUID,
        organizationId: UUID,
    ) {
        organizationRepository.getOrganization(organizationId)

        organizationFollowRepository.deleteByOrganizationIdAndUserId(organizationId, userId)
    }
}
