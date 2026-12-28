package com.techtaurant.mainserver.post.enums

enum class PostCoauthorCandidateFollowRelation {
    /** 서로 팔로우하는 사용자 */
    MUTUAL,

    /** 내가 팔로우하지만 나를 팔로우하지 않는 사용자 */
    FOLLOWING,

    /** 나를 팔로우하지만 내가 팔로우하지 않는 사용자 */
    FOLLOWER,
}
