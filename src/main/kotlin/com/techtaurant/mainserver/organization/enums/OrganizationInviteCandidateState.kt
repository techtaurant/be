package com.techtaurant.mainserver.organization.enums

enum class OrganizationInviteCandidateState {
    /** 초대할 수 있는 사용자 */
    INVITABLE,

    /** 이미 조직 멤버인 사용자 */
    ALREADY_MEMBER,

    /** 이미 대기 중인 초대가 있는 사용자 */
    ALREADY_INVITED,

    /** 대기 중인 가입 요청이 있는 사용자 */
    ALREADY_REQUESTED,
}
