package com.techtaurant.mainserver.post.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.user.entity.User;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 게시글 조회 이벤트 로그 엔티티
 * 각 조회 이벤트를 기록하여 실시간 통계 집계에 사용합니다.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostViewLog extends EntityBase {
    /** 조회된 게시글 */
    @NonNull
    private Post post;

    /** 조회한 사용자 (비회원 조회는 null) */
    private User user;

    /** 조회한 IP 주소 */
    private String ipAddress;

    /** 브라우저 User-Agent */
    private String userAgent;
}
