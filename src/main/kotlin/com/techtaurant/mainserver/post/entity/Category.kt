package com.techtaurant.mainserver.post.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.user.entity.User
import java.util.UUID

/**
 * 계층형 카테고리 엔티티
 * 최대 5단계 depth까지 지원하며, 경로 기반으로 카테고리를 관리합니다.
 * 소유자는 사용자 또는 조직 중 하나이고, 같은 소유자 안에서는 동일한 path를 가질 수 없습니다.
 *
 * @property user 카테고리를 가진 사용자 (조직 카테고리면 null)
 * @property name 카테고리 이름 (예: "spring")
 * @property path 전체 경로 (예: "java/spring/deepdive")
 * @property depth 현재 depth (1~5)
 * @property parent 부모 카테고리 (nullable)
 * @property organizationId 카테고리를 가진 조직 ID (사용자 카테고리면 null)
 */
class Category(
    var user: User?,
    var name: String,
    var path: String,
    var depth: Int,
    var parent: Category? = null,
    var children: MutableList<Category> = mutableListOf(),
    var organizationId: UUID? = null,
) : EntityBase()
