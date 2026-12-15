package com.techtaurant.mainserver.post.entity

import com.techtaurant.mainserver.common.base.EntityBase

/**
 * 계층형 카테고리 엔티티
 * 최대 5단계 depth까지 지원하며, 경로 기반으로 카테고리를 관리합니다.
 * 같은 path의 카테고리는 하나뿐이고 여러 사용자와 조직의 글이 함께 씁니다.
 * 누구의 카테고리인지는 카테고리가 아니라 글의 작성자와 발행 조직으로 정합니다.
 *
 * @property name 카테고리 이름 (예: "spring")
 * @property path 전체 경로 (예: "java/spring/deepdive")
 * @property depth 현재 depth (1~5)
 * @property parent 부모 카테고리 (nullable)
 */
class Category(
    var name: String,
    var path: String,
    var depth: Int,
    var parent: Category? = null,
    var children: MutableList<Category> = mutableListOf(),
) : EntityBase()
