package com.techtaurant.mainserver.series.application

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.series.entity.Series
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * 보는 사람 기준으로 시리즈를 관리(이름·소개 수정, 삭제)하고 글을 담고 뺄 수 있는지 판정합니다.
 * 개인 시리즈는 주인만 둘 다 할 수 있습니다. 조직 시리즈는 그 조직 멤버인 만든 사람과 조직 관리자가 관리하고,
 * 글을 담고 빼는 일은 그 조직 멤버 누구나 할 수 있습니다.
 */
@Component
class SeriesPermissionPolicy(
    private val organizationMemberRepository: OrganizationMemberRepository,
) {
    // 목록은 시리즈마다 멤버십을 조회하지 않도록 보는 사람의 조직 역할을 한 번에 읽는다.
    fun getSeriesPermissions(
        seriesList: List<Series>,
        viewerId: UUID?,
    ): Map<UUID, SeriesPermission> {
        if (viewerId == null) {
            return seriesList.associate { series -> series.id!! to SeriesPermission.NONE }
        }

        val organizationIds = seriesList.mapNotNull { it.ownerOrganization?.id }.distinct()
        val viewerRoleByOrganizationId =
            if (organizationIds.isEmpty()) {
                emptyMap()
            } else {
                organizationMemberRepository
                    .findAllByUserIdAndOrganizationIdIn(viewerId, organizationIds)
                    .associate { member -> member.organization.id!! to member.role }
            }

        return seriesList.associate { series ->
            val viewerRole = series.ownerOrganization?.id?.let(viewerRoleByOrganizationId::get)
            series.id!! to decideSeriesPermission(series, viewerId, viewerRole)
        }
    }

    fun decideSeriesPermission(
        series: Series,
        viewerId: UUID,
        viewerRole: OrganizationRole?,
    ): SeriesPermission {
        if (series.ownerOrganization == null) {
            val isOwner = series.ownerUser?.id == viewerId
            return SeriesPermission(canManage = isOwner, canEditPosts = isOwner)
        }

        val isMemberCreator = series.creator.id == viewerId && viewerRole != null
        return SeriesPermission(
            canManage = isMemberCreator || viewerRole == OrganizationRole.ADMIN,
            canEditPosts = viewerRole != null,
        )
    }
}

data class SeriesPermission(
    val canManage: Boolean,
    val canEditPosts: Boolean,
) {
    companion object {
        val NONE = SeriesPermission(canManage = false, canEditPosts = false)
    }
}
