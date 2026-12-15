package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.post.dto.PostPublishTargetOrganizationResponse
import com.techtaurant.mainserver.post.dto.PostPublishTargetUserResponse
import com.techtaurant.mainserver.post.dto.PostPublishTargetsResponse
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 글쓰기 화면에서 고를 수 있는 발행 위치(내 블로그와 내가 멤버인 조직)를 조회합니다.
 * 조직 글 작성은 그 조직 멤버만 할 수 있으므로, 여기 나온 조직이 곧 글 작성 요청의 organizationId로 보낼 수 있는 조직입니다.
 */
@Service
class PostPublishTargetReadService(
    private val userRepository: UserRepository,
    private val userProfileImageResolver: UserProfileImageResolver,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val postOrganizationResolver: PostOrganizationResolver,
) {
    @Transactional(readOnly = true)
    fun getPublishTargets(userId: UUID): PostPublishTargetsResponse {
        val user = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        val userTarget =
            PostPublishTargetUserResponse(id = userId, name = user.name, profileImageUrl = userProfileImageResolver.resolve(user))

        val memberships = organizationMemberRepository.findAllByUserId(userId)
        val organizationById = postOrganizationResolver.resolveByOrganizationIds(memberships.map { it.organization.id!! })
        // 멤버십을 읽은 뒤 조직이 삭제되면 멤버십도 함께 지워지므로, 조직을 찾지 못한 멤버십은 뺀다.
        val organizationTargets =
            memberships.mapNotNull { membership ->
                val organization = organizationById[membership.organization.id!!] ?: return@mapNotNull null
                PostPublishTargetOrganizationResponse.from(organization, membership.role)
            }

        return PostPublishTargetsResponse(user = userTarget, organizations = organizationTargets)
    }
}
