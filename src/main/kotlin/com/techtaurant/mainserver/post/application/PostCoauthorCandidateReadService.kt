package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.organization.application.getOrganization
import com.techtaurant.mainserver.organization.application.validateMember
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.dto.PostCoauthorCandidateResponse
import com.techtaurant.mainserver.post.enums.PostCoauthorCandidateFollowRelation
import com.techtaurant.mainserver.post.enums.PostCoauthorCandidateState
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 글쓰기 화면의 공동 저자 후보를 조회합니다.
 *
 * 후보는 내가 팔로우하거나 나를 팔로우하는 사용자이고, 추가 가능 여부는 글 작성·수정이 공동 저자를 검증하는 규칙과 같은 조회로 판정합니다.
 * 맞팔로우는 작성자 기준 [UserFollowRepository.findMutualFollowUserIds], 조직 글이면 그 조직 멤버인지를 보므로,
 * ADDABLE로 보인 사용자를 지정하면 검증을 통과하고 막힌 이유는 지정했을 때 돌아올 오류와 같습니다.
 */
@Service
class PostCoauthorCandidateReadService(
    private val userFollowRepository: UserFollowRepository,
    private val userProfileImageResolver: UserProfileImageResolver,
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
) {
    // 조직을 지정하면 글 작성과 같이 그 조직 멤버만 조회할 수 있다. 비멤버가 다른 조직의 멤버 구성을 엿보지 못하게 한다.
    @Transactional(readOnly = true)
    fun getCoauthorCandidates(
        userId: UUID,
        name: String?,
        organizationId: UUID?,
    ): List<PostCoauthorCandidateResponse> {
        val organizationMemberIds = organizationId?.let { findOrganizationMemberIds(it, userId) }
        val followingUsers = userFollowRepository.findAllByFollowerIdOrderByCreatedAtDesc(userId).map { it.following }
        val followerUsers = userFollowRepository.findAllByFollowingIdOrderByCreatedAtDesc(userId).map { it.follower }
        val followingUserIds = followingUsers.map { it.id!! }.toSet()
        val mutualFollowUserIds = userFollowRepository.findMutualFollowUserIds(userId).toSet()

        val candidateUsers = (followingUsers + followerUsers).distinctBy { it.id }.filter { it.matchesName(name) }
        val profileImageUrlByUserId = userProfileImageResolver.resolve(candidateUsers)

        val candidates =
            candidateUsers.map { user ->
                val candidateUserId = user.id!!
                val followRelation =
                    when (candidateUserId) {
                        in mutualFollowUserIds -> PostCoauthorCandidateFollowRelation.MUTUAL
                        in followingUserIds -> PostCoauthorCandidateFollowRelation.FOLLOWING
                        else -> PostCoauthorCandidateFollowRelation.FOLLOWER
                    }
                val isOrganizationMember = organizationMemberIds?.let { candidateUserId in it }
                PostCoauthorCandidateResponse(
                    userId = candidateUserId,
                    name = user.name,
                    profileImageUrl = profileImageUrlByUserId[candidateUserId] ?: user.getFallbackProfileImageUrl(),
                    followRelation = followRelation,
                    isOrganizationMember = isOrganizationMember,
                    state = decideCandidateState(followRelation, isOrganizationMember),
                )
            }
        // 지정할 수 있는 사람을 먼저, 그 안에서는 맞팔로우·팔로잉·팔로워 순으로 보여 주고 같은 묶음은 최근 팔로우 순서를 지킨다.
        return candidates.sortedWith(compareBy({ it.state != PostCoauthorCandidateState.ADDABLE }, { it.followRelation }))
    }

    private fun findOrganizationMemberIds(
        organizationId: UUID,
        userId: UUID,
    ): Set<UUID> {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateMember(organizationId, userId)
        return organizationMemberRepository.findAllByOrganizationId(organizationId).map { it.user.id!! }.toSet()
    }

    // 글 작성 검증이 맞팔로우를 조직 멤버보다 먼저 보므로, 둘 다 어긋나면 맞팔로우 아님을 이유로 돌려준다.
    private fun decideCandidateState(
        followRelation: PostCoauthorCandidateFollowRelation,
        isOrganizationMember: Boolean?,
    ): PostCoauthorCandidateState =
        when {
            followRelation != PostCoauthorCandidateFollowRelation.MUTUAL -> PostCoauthorCandidateState.NOT_MUTUAL_FOLLOW
            isOrganizationMember == false -> PostCoauthorCandidateState.NOT_ORGANIZATION_MEMBER
            else -> PostCoauthorCandidateState.ADDABLE
        }

    private fun User.matchesName(name: String?): Boolean = name.isNullOrBlank() || this.name.contains(name.trim(), ignoreCase = true)
}
