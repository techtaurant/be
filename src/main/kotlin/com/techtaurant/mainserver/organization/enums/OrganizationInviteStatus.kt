package com.techtaurant.mainserver.organization.enums

enum class OrganizationInviteStatus {
    /** 초대받은 사용자의 응답을 기다리는 상태. 같은 조직·사용자에 하나만 있을 수 있다. */
    PENDING,

    /** 초대받은 사용자가 수락해 멤버가 된 상태 */
    ACCEPTED,

    /** 초대받은 사용자가 거절한 상태 */
    DECLINED,

    /** 관리자가 응답 전에 취소한 상태 */
    CANCELED,

    /** 만료 시각까지 응답이 없어 만료된 상태 */
    EXPIRED,
}
