package com.techtaurant.mainserver.comment.infrastructure.out;

import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import java.util.List;
import java.util.UUID;

public interface CommentLikeLogRepositoryCustom {
    CommentLikeLog save(CommentLikeLog log);

    void delete(CommentLikeLog log);

    CommentLikeLog findByCommentIdAndUserId(UUID commentId, UUID userId);

    CommentLikeLog findByCommentIdAndUserIdForUpdate(UUID commentId, UUID userId);

    List<CommentLikeLog> findByCommentIdInAndUserId(List<UUID> commentIds, UUID userId);
}
