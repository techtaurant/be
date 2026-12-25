package com.techtaurant.mainserver.organization.enums

enum class OrganizationJoinRequestStatus {
    /** 관리자의 처리를 기다리는 상태. 같은 조직·사용자에 하나만 있을 수 있다. */
    PENDING,

    /** 관리자가 승인해 멤버가 된 상태 */
    APPROVED,

    /** 관리자가 거절한 상태 */
    REJECTED,

    /** 요청한 사용자가 처리 전에 취소한 상태 */
    CANCELED,

    /** 처리 기한까지 관리자가 처리하지 않아 만료된 상태 */
    EXPIRED,
}
