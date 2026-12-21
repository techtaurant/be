package com.techtaurant.mainserver.comment.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.user.entity.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 댓글 엔티티
 * 게시물에 대한 댓글을 표현하며, 댓글에 대한 대댓글까지 지원합니다(최대 1depth).
 * 삭제 시 실제 DELETE 대신 삭제 시각을 기록하고, 내용은 서비스 레이어에서 해시 문자열로 치환합니다.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Comment extends EntityBase {
    /** 댓글 내용 */
    @NonNull
    private String content;

    /** 댓글이 달린 게시물 */
    @NonNull
    private Post post;

    /** 댓글 작성자 */
    @NonNull
    private User author;

    /** 부모 댓글 (대댓글인 경우만 값이 있음) */
    private Comment parent;

    /** 댓글 깊이 (0: 일반 댓글, 1: 대댓글) */
    private int depth;

    /** 좋아요 수 */
    private long likeCount;

    /** 대댓글 수 (depth=0인 댓글에만 의미 있음) */
    private long replyCount;

    /** 자식 댓글 (대댓글들) */
    @Builder.Default
    @NonNull
    private List<Comment> children = new ArrayList<>();

    /** 삭제 시각 */
    private Instant deletedAt;
}
