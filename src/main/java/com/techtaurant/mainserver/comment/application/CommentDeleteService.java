package com.techtaurant.mainserver.comment.application;

import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.post.application.PostDailyStatsService;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 댓글 삭제 서비스
 * soft delete 방식으로 댓글을 삭제하며, 원문 내용은 해시 문자열로 치환합니다.
 */
@Service
@RequiredArgsConstructor
public class CommentDeleteService {
    private static final String HASH_ALGORITHM = "SHA-256";

    private final CommentRepository commentRepository;
    private final PostRepository postRepository;
    private final PostDailyStatsService postDailyStatsService;

    /**
     * 댓글을 soft delete 처리합니다.
     * 내용은 SHA-256 해시 문자열로 치환되며, 대댓글은 그대로 유지됩니다.
     *
     * @param commentId 삭제할 댓글 ID
     * @param userId 요청 사용자 ID
     * @throws ApiException 댓글 없음(COMMENT_NOT_FOUND), 이미 삭제됨(COMMENT_ALREADY_DELETED), 권한 없음(COMMENT_AUTHOR_MISMATCH)
     */
    @Transactional
    public void deleteComment(UUID commentId, UUID userId) {
        Comment comment = commentRepository
                .findById(commentId)
                .orElseThrow(() -> new ApiException(CommentStatus.COMMENT_NOT_FOUND));

        if (comment.getDeletedAt() != null) {
            throw new ApiException(CommentStatus.COMMENT_ALREADY_DELETED);
        }

        if (!Objects.equals(comment.getAuthor().getId(), userId)) {
            throw new ApiException(CommentStatus.COMMENT_AUTHOR_MISMATCH);
        }

        comment.setContent(hashContent(comment.getContent()));
        comment.setDeletedAt(Instant.now());

        commentRepository.save(comment);
        Comment parent = comment.getParent();
        UUID parentId = parent == null ? null : parent.getId();
        if (parentId != null) {
            commentRepository.decrementReplyCount(parentId);
        }
        postRepository.decrementCommentCount(
                Objects.requireNonNull(comment.getPost().getId()));
        postDailyStatsService.decrementCommentCount(
                Objects.requireNonNull(comment.getPost().getId()), DateUtils.toUtcDate(comment.getCreatedAt()));
    }

    @SneakyThrows(NoSuchAlgorithmException.class)
    private String hashContent(String content) {
        byte[] digest = MessageDigest.getInstance(HASH_ALGORITHM).digest(content.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexDigest = new StringBuilder();
        for (byte digestByte : digest) {
            hexDigest.append(String.format("%02x", digestByte));
        }
        return hexDigest.toString();
    }
}
