package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 게시글 좋아요/싫어요 로그 생성 및 수정 서비스
 * 사용자의 게시글 평가 이벤트를 기록하여 실시간 통계 집계를 지원합니다.
 */
@Service
@RequiredArgsConstructor
public class PostLikeLogService {
    private final PostLikeLogRepository postLikeLogRepository;
    private final PostRepository postRepository;
    private final UserRepository userRepository;
    private final PostDailyStatsService postDailyStatsService;
    private final NotificationWriteService notificationWriteService;

    /**
     * 게시글 좋아요 상태를 기록합니다.
     * 동일한 사용자의 기존 로그가 있으면 상태를 전이하고, 없으면 새로 생성합니다.
     *
     * @param postId 평가할 게시글 ID
     * @param userId 평가한 사용자 ID
     * @param likeStatus 좋아요 상태 (NONE: 취소, LIKE: 좋아요, DISLIKE: 싫어요)
     * @throws ApiException 게시글 또는 사용자가 존재하지 않는 경우
     */
    @Transactional
    public void recordLike(UUID postId, UUID userId, LikeStatus likeStatus) {
        Post post = postRepository.findById(postId).orElseThrow(() -> new ApiException(PostStatus.POST_NOT_FOUND));

        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));

        PostLikeLog existingLog = postLikeLogRepository.findByPostIdAndUserIdForUpdate(postId, userId);

        if (existingLog != null) {
            boolean previousIsLiked = existingLog.getIsLiked();
            LocalDate statDate = toStatDate(existingLog);

            switch (likeStatus) {
                case NONE -> {
                    // 좋아요/싫어요 취소 → 로그 삭제, 카운트 복원
                    postLikeLogRepository.delete(existingLog);
                    updateLikeCount(postId, !previousIsLiked, statDate);
                    if (previousIsLiked) {
                        // LIKE → NONE: 좋아요 알림 제거
                        notificationWriteService.deletePostLikeNotification(userId, postId);
                    }
                }
                case LIKE -> {
                    if (!previousIsLiked) {
                        // DISLIKE → LIKE: +2
                        existingLog.setIsLiked(true);
                        PostLikeLog savedLog = postLikeLogRepository.save(existingLog);
                        LocalDate updatedStatDate = toStatDate(savedLog);
                        updateLikeCount(postId, true, updatedStatDate);
                        updateLikeCount(postId, true, updatedStatDate);
                        notifyPostLiked(post, userId);
                    }
                }
                case DISLIKE -> {
                    if (previousIsLiked) {
                        // LIKE → DISLIKE: -2
                        existingLog.setIsLiked(false);
                        PostLikeLog savedLog = postLikeLogRepository.save(existingLog);
                        LocalDate updatedStatDate = toStatDate(savedLog);
                        updateLikeCount(postId, false, updatedStatDate);
                        updateLikeCount(postId, false, updatedStatDate);
                        // LIKE → DISLIKE: 좋아요 알림 제거
                        notificationWriteService.deletePostLikeNotification(userId, postId);
                    }
                }
            }
        } else {
            switch (likeStatus) {
                case NONE -> {
                    /* 이미 중립 상태, 무시 */
                }
                case LIKE -> {
                    PostLikeLog savedLog = postLikeLogRepository.save(PostLikeLog.builder()
                            .post(post)
                            .user(user)
                            .isLiked(true)
                            .build());
                    updateLikeCount(postId, true, toStatDate(savedLog));
                    notifyPostLiked(post, userId);
                }
                case DISLIKE -> {
                    PostLikeLog savedLog = postLikeLogRepository.save(PostLikeLog.builder()
                            .post(post)
                            .user(user)
                            .isLiked(false)
                            .build());
                    updateLikeCount(postId, false, toStatDate(savedLog));
                }
            }
        }
    }

    /**
     * 좋아요 상태 변경에 따라 Post와 DailyStats의 likeCount를 원자적으로 갱신합니다.
     *
     * @param postId 게시물 ID
     * @param increment true이면 증가, false이면 감소
     */
    private void updateLikeCount(UUID postId, boolean increment, LocalDate statDate) {
        if (increment) {
            postRepository.incrementLikeCount(postId);
            postDailyStatsService.incrementLikeCount(postId, statDate);
        } else {
            postRepository.decrementLikeCount(postId);
            postDailyStatsService.decrementLikeCount(postId, statDate);
        }
    }

    /**
     * 게시물 작성자에게 좋아요 알림을 생성합니다. 본인 게시물 좋아요는 알림을 생성하지 않습니다.
     */
    private void notifyPostLiked(Post post, UUID actorUserId) {
        UUID authorId = post.getAuthor().getId();
        if (authorId == null) {
            return;
        }
        if (authorId.equals(actorUserId)) {
            return;
        }
        notificationWriteService.createPostLikeNotification(
                actorUserId, authorId, Objects.requireNonNull(post.getId()), null);
    }

    private LocalDate toStatDate(PostLikeLog log) {
        return DateUtils.toUtcDate(log.getCreatedAt());
    }
}
