package com.techtaurant.mainserver.comment.enums;

import com.techtaurant.mainserver.common.status.StatusIfs;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 댓글 관련 상태 코드
 */
@RequiredArgsConstructor
public enum CommentStatus implements StatusIfs {
    COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 7001, "댓글을 찾을 수 없습니다"),
    COMMENT_PARENT_MISMATCH(HttpStatus.BAD_REQUEST.value(), 7002, "부모 댓글이 다른 게시물의 댓글입니다"),
    COMMENT_MAX_DEPTH_EXCEEDED(HttpStatus.BAD_REQUEST.value(), 7003, "대댓글의 답글은 작성할 수 없습니다"),
    COMMENT_AUTHOR_MISMATCH(HttpStatus.FORBIDDEN.value(), 7004, "댓글 작성자만 수행할 수 있습니다"),
    COMMENT_ALREADY_DELETED(HttpStatus.GONE.value(), 7005, "이미 삭제된 댓글입니다"),
    ;

    private final int httpStatusCode;
    private final int customStatusCode;
    private final String description;

    @Override
    public int getHttpStatusCode() {
        return this.httpStatusCode;
    }

    @Override
    public int getCustomStatusCode() {
        return this.customStatusCode;
    }

    @Override
    public String getDescription() {
        return this.description;
    }
}
