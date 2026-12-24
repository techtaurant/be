package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.organization.enums.OrganizationRole
import java.util.UUID

/** 게시물과 시리즈의 수정·삭제 권한을 판정합니다. 조직을 떠나면 작성자도 권한을 잃습니다. */
internal object ContentPermissionPolicy {
    fun decide(
        creatorId: UUID?,
        organizationId: UUID?,
        viewerId: UUID,
        viewerRole: OrganizationRole?,
    ): ContentPermission {
        val isCreator = creatorId == viewerId
        if (organizationId == null) {
            return ContentPermission(canEdit = isCreator, canDelete = isCreator)
        }

        val isMemberCreator = isCreator && viewerRole != null
        return ContentPermission(
            canEdit = isMemberCreator,
            canDelete = isMemberCreator || viewerRole == OrganizationRole.ADMIN,
        )
    }
}

data class ContentPermission(
    val canEdit: Boolean,
    val canDelete: Boolean,
) {
    companion object {
        val NONE = ContentPermission(canEdit = false, canDelete = false)
    }
}
