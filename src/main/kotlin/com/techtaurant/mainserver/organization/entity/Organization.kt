package com.techtaurant.mainserver.organization.entity

import com.techtaurant.mainserver.common.base.EntityBase
import java.util.UUID

/**
 * 조직 엔티티
 *
 * @property name 조직 이름
 * @property description 조직 소개 (nullable)
 * @property logoAttachmentId 로고 첨부파일 식별자 (nullable)
 * @property isAcceptingJoinRequests 비멤버의 가입 요청을 받는지 여부
 */
class Organization(
    var name: String,
    var description: String?,
    var logoAttachmentId: UUID?,
    var isAcceptingJoinRequests: Boolean = true,
) : EntityBase()
