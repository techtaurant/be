package com.techtaurant.mainserver.series.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.user.entity.User

/**
 * 시리즈 엔티티
 * 글의 순서 있는 묶음이다. 주인은 [ownerUser]와 [ownerOrganization] 중 정확히 하나이고,
 * 조직 시리즈의 수정·삭제 권한을 판정할 수 있도록 [creator]를 따로 기록한다.
 *
 * @property ownerUser 시리즈를 가진 사용자 (조직 시리즈면 null)
 * @property ownerOrganization 시리즈를 가진 조직 (개인 시리즈면 null)
 * @property creator 시리즈를 만든 사용자
 * @property title 시리즈 이름 (최대 40자)
 * @property description 시리즈 소개 (nullable)
 */
class Series(
    val ownerUser: User?,
    val ownerOrganization: Organization?,
    val creator: User,
    var title: String,
    var description: String?,
) : EntityBase()
