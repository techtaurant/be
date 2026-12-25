package com.techtaurant.mainserver.organization.dto

/**
 * 저장할 조직 이름. [OrganizationNameLengthValidator]와 서비스가 이 함수 하나로 앞뒤 공백을 정리하므로 검증을 통과한 이름은 저장할 때도 같은 길이다.
 */
fun normalizeOrganizationName(rawName: String): String = rawName.trim()
