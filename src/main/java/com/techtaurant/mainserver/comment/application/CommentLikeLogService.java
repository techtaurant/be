package com.techtaurant.mainserver.comment.application;

import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentLikeLogRepository;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 댓글 좋아요/싫어요 로그 생성 및 수정 서비스
 * 사용자의 댓글 평가 이벤트를 기록하여 실시간 통계 집계를 지원합니다.
 */
@Service
@RequiredArgsConstructor
public class CommentLikeLogService {
    private final CommentLikeLogRepository commentLikeLogRepository;
    private final CommentRepository commentRepository;
    private final UserRepository userRepository;
    private final NotificationWriteService notificationWriteService;

    /**
     * 댓글 좋아요 상태를 기록합니다.
     * LikeStatus에 따라 로그를 생성, 수정, 또는 삭제합니다.
     *
     * @param commentId 평가할 댓글 ID
     * @param userId 평가한 사용자 ID
     * @param likeStatus 좋아요 상태 (NONE: 취소, LIKE: 좋아요, DISLIKE: 싫어요)
     * @throws ApiException 댓글 또는 사용자가 존재하지 않는 경우
     */
    @Transactional
    public void recordLike(UUID commentId, UUID userId, LikeStatus likeStatus) {
        Comment comment = commentRepository
                .findById(commentId)
                .orElseThrow(() -> new ApiException(CommentStatus.COMMENT_NOT_FOUND));

        if (comment.getDeletedAt() != null) {
            throw new ApiException(CommentStatus.COMMENT_ALREADY_DELETED);
        }

        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));

        CommentLikeLog existingLog = commentLikeLogRepository.findByCommentIdAndUserIdForUpdate(commentId, userId);

        if (existingLog != null) {
            boolean previousIsLiked = existingLog.getIsLiked();

            switch (likeStatus) {
                case NONE -> {
                    commentLikeLogRepository.delete(existingLog);
                    updateLikeCount(commentId, !previousIsLiked);
                    if (previousIsLiked) {
                        // LIKE → NONE: 좋아요 알림 제거
                        notificationWriteService.deleteCommentLikeNotification(userId, commentId);
                    }
                }
                case LIKE -> {
                    if (!previousIsLiked) {
                        existingLog.setIsLiked(true);
                        commentLikeLogRepository.save(existingLog);
                        updateLikeCount(commentId, true);
                        updateLikeCount(commentId, true);
                        notifyCommentLiked(comment, userId);
                    }
                }
                case DISLIKE -> {
                    if (previousIsLiked) {
                        existingLog.setIsLiked(false);
                        commentLikeLogRepository.save(existingLog);
                        updateLikeCount(commentId, false);
                        updateLikeCount(commentId, false);
                        // LIKE → DISLIKE: 좋아요 알림 제거
                        notificationWriteService.deleteCommentLikeNotification(userId, commentId);
                    }
                }
            }
        } else {
            switch (likeStatus) {
                case NONE -> {}
                case LIKE -> {
                    commentLikeLogRepository.save(CommentLikeLog.builder()
                            .comment(comment)
                            .user(user)
                            .isLiked(true)
                            .build());
                    updateLikeCount(commentId, true);
                    notifyCommentLiked(comment, userId);
                }
                case DISLIKE -> {
                    commentLikeLogRepository.save(CommentLikeLog.builder()
                            .comment(comment)
                            .user(user)
                            .isLiked(false)
                            .build());
                    updateLikeCount(commentId, false);
                }
            }
        }
    }

    /**
     * 좋아요 상태 변경에 따라 Comment의 likeCount를 원자적으로 갱신합니다.
     *
     * @param commentId 댓글 ID
     * @param increment true이면 증가, false이면 감소
     */
    private void updateLikeCount(UUID commentId, boolean increment) {
        if (increment) {
            commentRepository.incrementLikeCount(commentId);
        } else {
            commentRepository.decrementLikeCount(commentId);
        }
    }

    /**
     * 댓글 작성자에게 좋아요 알림을 생성합니다. 본인 댓글 좋아요는 알림을 생성하지 않습니다.
     */
    private void notifyCommentLiked(Comment comment, UUID actorUserId) {
        UUID authorId = comment.getAuthor().getId();
        if (authorId == null) {
            return;
        }
        if (authorId.equals(actorUserId)) {
            return;
        }
        notificationWriteService.createCommentLikeNotification(
                actorUserId,
                authorId,
                Objects.requireNonNull(comment.getPost().getId()),
                Objects.requireNonNull(comment.getId()),
                null);
    }
}
