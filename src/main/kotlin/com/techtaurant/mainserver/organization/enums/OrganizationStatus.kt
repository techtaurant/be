package com.techtaurant.mainserver.organization.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class OrganizationStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    ORGANIZATION_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 9001, "조직을 찾을 수 없습니다"),
    ORGANIZATION_NAME_ALREADY_EXISTS(HttpStatus.CONFLICT.value(), 9002, "이미 사용 중인 조직 이름입니다"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
