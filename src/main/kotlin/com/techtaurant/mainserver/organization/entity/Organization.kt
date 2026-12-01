package com.techtaurant.mainserver.organization.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.user.entity.User
import java.util.UUID

/**
 * 조직 엔티티
 * 조직 이름은 대소문자를 구분하지 않고 서비스 전체에서 겹칠 수 없다.
 *
 * @property name 조직 이름
 * @property description 조직 소개 (nullable)
 * @property logoAttachmentId 로고 첨부파일 식별자 (nullable)
 * @property creator 조직을 만든 사용자
 */
class Organization(
    var name: String,
    var description: String?,
    var logoAttachmentId: UUID?,
    val creator: User,
) : EntityBase()
