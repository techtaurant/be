package com.techtaurant.mainserver.comment.application;

import com.techtaurant.mainserver.comment.dto.CommentResponse;
import com.techtaurant.mainserver.comment.dto.CreateCommentRequest;
import com.techtaurant.mainserver.comment.dto.UpdateCommentRequest;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.post.application.PostDailyStatsService;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 댓글 쓰기 서비스
 * 댓글 생성 및 검증 로직을 담당합니다.
 */
@Service
@RequiredArgsConstructor
public class CommentWriteService {
    private final CommentRepository commentRepository;
    private final PostRepository postRepository;
    private final UserRepository userRepository;
    private final PostDailyStatsService postDailyStatsService;
    private final NotificationWriteService notificationWriteService;

    /**
     * 댓글을 생성합니다.
     * 게시물 존재 확인, 부모 댓글 검증을 수행합니다.
     *
     * @param userId 댓글 작성자 ID
     * @param request 댓글 생성 요청
     * @return 생성된 댓글 응답
     * @throws ApiException 게시물을 찾을 수 없음, 부모 댓글을 찾을 수 없음,
     *                     부모 댓글이 다른 게시물의 댓글, 대대댓글 시도
     */
    @Transactional
    public CommentResponse createComment(UUID userId, CreateCommentRequest request) {
        PostAndAuthor postAndAuthor = validatePostAndAuthor(request.getPostId(), userId);
        Post post = postAndAuthor.getPost();
        User author = postAndAuthor.getAuthor();
        Comment parent = resolveParent(request.getParentId(), request.getPostId());

        int depth = parent == null ? 0 : 1;

        Comment comment = Comment.builder()
                .content(request.getContent())
                .post(post)
                .author(author)
                .parent(parent)
                .depth(depth)
                .build();

        Comment savedComment = commentRepository.save(comment);
        LocalDate statDate = DateUtils.toUtcDate(savedComment.getCreatedAt());

        UUID parentId = parent == null ? null : parent.getId();
        if (parentId != null) {
            commentRepository.incrementReplyCount(parentId);
        }
        postRepository.incrementCommentCount(request.getPostId());
        postDailyStatsService.incrementCommentCount(request.getPostId(), statDate);
        createCommentNotifications(userId, post, parent, savedComment);

        return CommentResponse.from(savedComment);
    }

    private void createCommentNotifications(UUID actorUserId, Post post, Comment parent, Comment savedComment) {
        List<UUID> replyRecipientIds = collectParentAuthorIds(parent, actorUserId);
        UUID postAuthorId = post.getAuthor().getId();

        if (postAuthorId != null && !postAuthorId.equals(actorUserId) && !replyRecipientIds.contains(postAuthorId)) {
            notificationWriteService.createPostCommentNotification(
                    actorUserId,
                    postAuthorId,
                    Objects.requireNonNull(post.getId()),
                    Objects.requireNonNull(savedComment.getId()),
                    null);
        }

        for (UUID recipientUserId : replyRecipientIds) {
            notificationWriteService.createCommentReplyNotification(
                    actorUserId,
                    recipientUserId,
                    Objects.requireNonNull(post.getId()),
                    Objects.requireNonNull(savedComment.getId()),
                    null);
        }
    }

    /**
     * 댓글 내용을 수정합니다.
     * 본인 댓글만 수정 가능하며, 삭제된 댓글은 수정할 수 없습니다.
     *
     * @param commentId 수정할 댓글 ID
     * @param userId 요청 사용자 ID
     * @param request 댓글 수정 요청
     * @return 수정된 댓글 응답
     * @throws ApiException 댓글 없음(COMMENT_NOT_FOUND), 이미 삭제됨(COMMENT_ALREADY_DELETED), 권한 없음(COMMENT_AUTHOR_MISMATCH)
     */
    @Transactional
    public CommentResponse updateComment(UUID commentId, UUID userId, UpdateCommentRequest request) {
        Comment comment = commentRepository
                .findById(commentId)
                .orElseThrow(() -> new ApiException(CommentStatus.COMMENT_NOT_FOUND));

        if (comment.getDeletedAt() != null) {
            throw new ApiException(CommentStatus.COMMENT_ALREADY_DELETED);
        }

        if (!Objects.equals(comment.getAuthor().getId(), userId)) {
            throw new ApiException(CommentStatus.COMMENT_AUTHOR_MISMATCH);
        }

        comment.setContent(request.getContent());
        Comment savedComment = commentRepository.save(comment);

        return CommentResponse.from(savedComment);
    }

    /**
     * 게시물과 작성자를 검증합니다.
     *
     * @param postId 게시물 ID
     * @param userId 작성자 ID
     * @return 검증된 Post와 User의 Pair
     * @throws ApiException 게시물 또는 사용자를 찾을 수 없음
     */
    private PostAndAuthor validatePostAndAuthor(UUID postId, UUID userId) {
        Post post = postRepository.findById(postId).orElseThrow(() -> new ApiException(PostStatus.POST_NOT_FOUND));
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));
        return PostAndAuthor.builder().post(post).author(user).build();
    }

    /**
     * 부모 댓글을 검증합니다.
     * parentId가 null인 경우 null을 반환하고,
     * parentId가 있으면 부모 댓글이 존재하는지, 삭제되지 않았는지, 같은 게시물의 댓글인지, depth가 0인지 확인합니다.
     *
     * @param parentId 부모 댓글 ID (nullable)
     * @param postId 현재 게시물 ID
     * @return 부모 댓글 또는 null
     * @throws ApiException 부모 댓글을 찾을 수 없음, 부모 댓글이 다른 게시물,
     *                     대댓글의 답글 시도
     */
    private Comment resolveParent(UUID parentId, UUID postId) {
        if (parentId == null) {
            return null;
        }

        Comment parent = commentRepository
                .findById(parentId)
                .orElseThrow(() -> new ApiException(CommentStatus.COMMENT_NOT_FOUND));

        if (parent.getDeletedAt() != null) {
            throw new ApiException(CommentStatus.COMMENT_ALREADY_DELETED);
        }

        if (!Objects.equals(parent.getPost().getId(), postId)) {
            throw new ApiException(CommentStatus.COMMENT_PARENT_MISMATCH);
        }

        if (parent.getDepth() != 0) {
            throw new ApiException(CommentStatus.COMMENT_MAX_DEPTH_EXCEEDED);
        }

        return parent;
    }

    private List<UUID> collectParentAuthorIds(Comment parent, UUID actorUserId) {
        List<UUID> authorIds = new ArrayList<>();
        Set<UUID> visitedAuthorIds = new LinkedHashSet<>();
        Comment current = parent;

        while (current != null) {
            UUID authorId = current.getAuthor().getId();
            if (authorId != null && !authorId.equals(actorUserId) && visitedAuthorIds.add(authorId)) {
                authorIds.add(authorId);
            }
            current = current.getParent();
        }

        return authorIds;
    }

    @Value
    @Builder
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class PostAndAuthor {
        @NonNull
        Post post;

        @NonNull
        User author;
    }
}
