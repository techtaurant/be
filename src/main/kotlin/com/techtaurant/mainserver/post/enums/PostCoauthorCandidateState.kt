package com.techtaurant.mainserver.post.enums

enum class PostCoauthorCandidateState {
    /** 공동 저자로 지정할 수 있는 사용자 */
    ADDABLE,

    /** 맞팔로우가 아니라 지정할 수 없는 사용자. 지정하면 COAUTHOR_NOT_MUTUAL_FOLLOW로 거절된다 */
    NOT_MUTUAL_FOLLOW,

    /** 조직 글인데 그 조직 멤버가 아니라 지정할 수 없는 사용자. 지정하면 COAUTHOR_NOT_ORGANIZATION_MEMBER로 거절된다 */
    NOT_ORGANIZATION_MEMBER,
}
