package com.techtaurant.mainserver.post.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 일별 게시물 통계 엔티티
 */
@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostDailyStats extends EntityBase {
    /** 대상 게시물 */
    @NonNull
    private Post post;

    /** 통계 집계 일자 */
    @NonNull
    private LocalDate statDate;

    /** 해당 일자 조회 증분 */
    private long viewCount;

    /** 해당 일자 좋아요 증감 */
    private long likeCount;

    /** 해당 일자 댓글 증감 */
    private long commentCount;
}
