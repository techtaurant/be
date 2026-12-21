package com.techtaurant.mainserver.comment.application;

import com.techtaurant.mainserver.comment.dto.CommentCursor;
import com.techtaurant.mainserver.comment.dto.CommentListResponse;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.comment.enums.CommentSortType;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentLikeLogRepository;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepositoryCustom;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 댓글 읽기 서비스
 * 댓글 조회 로직을 담당합니다.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CommentReadService {
    private final CommentRepositoryCustom commentRepository;
    private final CommentLikeLogRepository commentLikeLogRepository;
    private final CommentResponseAssembler commentResponseAssembler;

    /**
     * 부모 댓글 목록을 커서 기반 페이지네이션으로 조회합니다.
     *
     * @param postId 게시물 ID
     * @param cursor 이전 응답의 nextCursor (null이면 첫 페이지)
     * @param size 페이지 크기
     * @param sortType 정렬 기준 (LATEST, LIKE, REPLY)
     * @return 커서 기반 페이지 응답
     */
    public CursorPageResponse<CommentListResponse> getParentComments(
            UUID postId, String cursor, int size, CommentSortType sortType, UUID userId) {
        CursorPageResponse<Comment> commentPage = getCommentPage(
                cursor,
                size,
                sortType,
                (commentCursor, pageSize) -> commentRepository.findParentCommentsIncludingDeletedWithConditions(
                        postId, commentCursor, pageSize, sortType));

        return CursorPageResponse.<CommentListResponse>builder()
                .content(mapCommentsWithLikeStatus(commentPage.getContent(), userId))
                .nextCursor(commentPage.getNextCursor())
                .hasNext(commentPage.getHasNext())
                .size(commentPage.getSize())
                .build();
    }

    /**
     * 대댓글 목록을 커서 기반 페이지네이션으로 조회합니다.
     *
     * @param parentId 부모 댓글 ID
     * @param cursor 이전 응답의 nextCursor (null이면 첫 페이지)
     * @param size 페이지 크기
     * @param sortType 정렬 기준 (LATEST, LIKE, REPLY)
     * @return 커서 기반 페이지 응답
     */
    public CursorPageResponse<CommentListResponse> getReplies(
            UUID parentId, String cursor, int size, CommentSortType sortType, UUID userId) {
        CursorPageResponse<Comment> commentPage = getCommentPage(
                cursor,
                size,
                sortType,
                (commentCursor, pageSize) -> commentRepository.findRepliesIncludingDeletedWithConditions(
                        parentId, commentCursor, pageSize, sortType));

        return CursorPageResponse.<CommentListResponse>builder()
                .content(mapCommentsWithLikeStatus(commentPage.getContent(), userId))
                .nextCursor(commentPage.getNextCursor())
                .hasNext(commentPage.getHasNext())
                .size(commentPage.getSize())
                .build();
    }

    private CursorPageResponse<Comment> getCommentPage(
            String cursor,
            int size,
            CommentSortType sortType,
            BiFunction<CommentCursor, Integer, List<Comment>> findComments) {
        CommentCursor commentCursor = cursor == null ? null : CommentCursor.decode(cursor);

        if (cursor != null && commentCursor == null) {
            return CursorPageResponse.<Comment>builder()
                    .content(Collections.emptyList())
                    .nextCursor(null)
                    .hasNext(false)
                    .size(0)
                    .build();
        }

        List<Comment> comments = findComments.apply(commentCursor, size + 1);

        boolean hasNext = comments.size() > size;
        List<Comment> content = comments.stream().limit(size).toList();

        String nextCursor;
        if (hasNext && !content.isEmpty()) {
            nextCursor = CommentCursor.from(content.get(content.size() - 1), sortType)
                    .encode();
        } else {
            nextCursor = null;
        }

        return CursorPageResponse.<Comment>builder()
                .content(content)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(content.size())
                .build();
    }

    /**
     * 댓글 목록에 사용자의 좋아요 상태를 매핑합니다.
     *
     * @param comments 댓글 목록
     * @param userId 사용자 ID (비회원인 경우 null)
     * @return 좋아요 상태가 포함된 응답 목록
     */
    private List<CommentListResponse> mapCommentsWithLikeStatus(List<Comment> comments, UUID userId) {
        if (comments.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, LikeStatus> likeStatusMap;
        if (userId == null) {
            likeStatusMap = Collections.emptyMap();
        } else {
            List<UUID> commentIds = comments.stream()
                    .map(comment -> Objects.requireNonNull(comment.getId()))
                    .toList();
            likeStatusMap = new LinkedHashMap<>();
            for (CommentLikeLog log : commentLikeLogRepository.findByCommentIdInAndUserId(commentIds, userId)) {
                likeStatusMap.put(
                        Objects.requireNonNull(log.getComment().getId()),
                        log.getIsLiked() ? LikeStatus.LIKE : LikeStatus.DISLIKE);
            }
        }

        return commentResponseAssembler.assemble(comments, likeStatusMap, userId);
    }
}
