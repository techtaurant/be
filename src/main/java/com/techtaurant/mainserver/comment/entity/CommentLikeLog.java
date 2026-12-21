package com.techtaurant.mainserver.comment.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.user.entity.User;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 댓글 좋아요 이벤트 로그 엔티티
 * 좋아요/취소 이벤트를 기록하여 실시간 통계 집계에 사용합니다.
 * 한 사용자는 같은 댓글에 대해 하나의 좋아요 상태만 가질 수 있습니다.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CommentLikeLog extends EntityBase {
    /** 좋아요된 댓글 */
    @NonNull
    private Comment comment;

    /** 좋아요한 사용자 */
    @NonNull
    private User user;

    /** TRUE: 좋아요, FALSE: 좋아요 취소 */
    @Builder.Default
    private boolean isLiked = true;
}
