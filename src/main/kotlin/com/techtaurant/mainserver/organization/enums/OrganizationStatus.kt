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
    ORGANIZATION_ADMIN_REQUIRED(HttpStatus.FORBIDDEN.value(), 9003, "조직 관리자만 수행할 수 있습니다"),
    ORGANIZATION_MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 9004, "조직 멤버를 찾을 수 없습니다"),
    ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED(HttpStatus.CONFLICT.value(), 9005, "조직의 마지막 관리자는 강등하거나 내보낼 수 없습니다"),
    ORGANIZATION_INVITE_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 9006, "대기 중인 조직 초대를 찾을 수 없습니다"),
    ORGANIZATION_INVITE_INVITEE_MISMATCH(HttpStatus.FORBIDDEN.value(), 9007, "초대받은 사용자만 수행할 수 있습니다"),
    ORGANIZATION_INVITE_EXPIRED(HttpStatus.GONE.value(), 9008, "만료된 조직 초대입니다"),
    ORGANIZATION_MEMBER_REQUIRED(HttpStatus.FORBIDDEN.value(), 9009, "조직 멤버만 수행할 수 있습니다"),
    ORGANIZATION_ALREADY_MEMBER(HttpStatus.CONFLICT.value(), 9010, "이미 조직 멤버입니다"),
    ORGANIZATION_NOT_ACCEPTING_JOIN_REQUESTS(HttpStatus.FORBIDDEN.value(), 9011, "가입 요청을 받지 않는 조직입니다"),
    ORGANIZATION_JOIN_REQUEST_ALREADY_EXISTS(HttpStatus.CONFLICT.value(), 9012, "이미 대기 중인 조직 가입 요청이 있습니다"),
    ORGANIZATION_JOIN_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 9013, "대기 중인 조직 가입 요청을 찾을 수 없습니다"),
    ORGANIZATION_JOIN_REQUEST_ALREADY_RESOLVED(HttpStatus.CONFLICT.value(), 9014, "이미 처리된 조직 가입 요청입니다"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
