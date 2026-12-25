package com.techtaurant.mainserver.organization.enums

enum class OrganizationInviteResult {
    /** 새 초대를 보낸 경우 */
    INVITED,

    /** 이미 조직 멤버라 건너뛴 경우 */
    ALREADY_MEMBER,

    /** 이미 대기 중인 초대가 있어 건너뛴 경우 */
    ALREADY_INVITED,
}
