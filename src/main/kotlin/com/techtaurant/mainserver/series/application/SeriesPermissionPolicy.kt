package com.techtaurant.mainserver.series.application

import com.techtaurant.mainserver.organization.application.ContentPermissionPolicy
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.series.entity.Series
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class SeriesPermissionPolicy(
    private val organizationMemberRepository: OrganizationMemberRepository,
) {
    fun getSeriesPermission(
        series: Series,
        viewerId: UUID?,
    ): SeriesPermission {
        if (viewerId == null) {
            return SeriesPermission.NONE
        }

        val viewerRole =
            series.organizationId?.let { organizationId ->
                organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, viewerId)?.role
            }
        return decideSeriesPermission(series, viewerId, viewerRole)
    }

    // 목록은 시리즈마다 멤버십을 조회하지 않도록 보는 사람의 조직 역할을 한 번에 읽는다.
    fun getSeriesPermissions(
        seriesList: List<Series>,
        viewerId: UUID?,
    ): Map<UUID, SeriesPermission> {
        if (viewerId == null) {
            return seriesList.associate { series -> series.id!! to SeriesPermission.NONE }
        }

        val organizationIds = seriesList.mapNotNull { it.organizationId }.distinct()
        val viewerRoleByOrganizationId =
            if (organizationIds.isEmpty()) {
                emptyMap()
            } else {
                organizationMemberRepository
                    .findAllByUserIdAndOrganizationIdIn(viewerId, organizationIds)
                    .associate { member -> member.organization.id!! to member.role }
            }

        return seriesList.associate { series ->
            val viewerRole = series.organizationId?.let(viewerRoleByOrganizationId::get)
            series.id!! to decideSeriesPermission(series, viewerId, viewerRole)
        }
    }

    private fun decideSeriesPermission(
        series: Series,
        viewerId: UUID,
        viewerRole: OrganizationRole?,
    ): SeriesPermission {
        val permission = ContentPermissionPolicy.decide(series.creator.id, series.organizationId, viewerId, viewerRole)
        return SeriesPermission(
            canEdit = permission.canEdit,
            canDelete = permission.canDelete,
            // 조직 시리즈의 글 구성은 이름·소개 수정 권한과 별개로 모든 멤버에게 허용한다.
            canEditPosts = if (series.organizationId == null) permission.canEdit else viewerRole != null,
        )
    }
}

data class SeriesPermission(
    val canEdit: Boolean,
    val canDelete: Boolean,
    val canEditPosts: Boolean,
) {
    companion object {
        val NONE = SeriesPermission(canEdit = false, canDelete = false, canEditPosts = false)
    }
}
