package com.techtaurant.mainserver.comment.infrastructure.out

import com.techtaurant.mainserver.comment.dto.CommentCursor
import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.comment.enums.CommentSortType
import java.util.Optional
import java.util.UUID

interface CommentRepository {
    fun save(comment: Comment): Comment

    fun saveAll(comments: Iterable<Comment>): List<Comment>

    fun deleteAllInBatch()

    /**
     * 댓글의 좋아요수를 원자적으로 1 증가시킵니다.
     *
     * flushAutomatically: 쿼리 실행 '전' 쓰기 지연 저장소의 변경사항을 DB에 반영(동기화).
     * clearAutomatically: 쿼리 실행 '후' 1차 캐시를 비워, 이후 조회 시 DB의 최신 값을 보장.
     *
     * clearAutomatically = false 이유:
     * 트랜잭션 내 다른 엔티티의 영속성(Lazy Loading 등)을 유지해야 하거나,
     * 업데이트 후 재조회가 불필요하여 불필요한 캐시 초기화/재조회 비용을 아끼기 위함.
     *
     * @param commentId 좋아요수를 증가시킬 댓글 ID
     */
    fun incrementLikeCount(commentId: UUID)

    /**
     * 댓글의 좋아요수를 원자적으로 1 감소시킵니다.
     *
     * flushAutomatically: 쿼리 실행 '전' 쓰기 지연 저장소의 변경사항을 DB에 반영(동기화).
     * clearAutomatically: 쿼리 실행 '후' 1차 캐시를 비워, 이후 조회 시 DB의 최신 값을 보장.
     *
     * clearAutomatically = false 이유:
     * 트랜잭션 내 다른 엔티티의 영속성(Lazy Loading 등)을 유지해야 하거나,
     * 업데이트 후 재조회가 불필요하여 불필요한 캐시 초기화/재조회 비용을 아끼기 위함.
     *
     * @param commentId 좋아요수를 감소시킬 댓글 ID
     */
    fun decrementLikeCount(commentId: UUID)

    /**
     * 부모 댓글의 대댓글 수를 원자적으로 1 증가시킵니다.
     *
     * @param commentId 부모 댓글 ID
     */
    fun incrementReplyCount(commentId: UUID)

    /**
     * 부모 댓글의 대댓글 수를 원자적으로 1 감소시킵니다.
     *
     * @param commentId 부모 댓글 ID
     */
    fun decrementReplyCount(commentId: UUID)

    /**
     * 게시물의 삭제되지 않은 댓글을 생성 시간 오름차순으로 조회합니다.
     * 대댓글은 부모 댓글 다음에 오도록 정렬됩니다.
     *
     * @param postId 게시물 ID
     * @return 댓글 목록 (생성 시간 오름차순)
     */
    fun findByPostIdAndDeletedAtIsNullOrderByCreatedAtAsc(postId: UUID): List<Comment>

    fun findById(id: UUID): Optional<Comment>

    fun existsById(id: UUID): Boolean

    /**
     * 삭제된 댓글을 포함해 댓글 ID 목록에 해당하는 댓글을 조회합니다.
     *
     * @param commentIds 댓글 ID 목록
     * @return 댓글 목록
     */
    fun findCommentsByIdsIncludingDeleted(commentIds: List<UUID>): List<Comment>

    /**
     * 삭제된 댓글을 포함해 부모 댓글 목록을 조회합니다. (depth=0)
     *
     * @param postId 게시물 ID
     * @param cursor 커서 (null이면 첫 페이지)
     * @param size 페이지 크기
     * @param sortType 정렬 타입
     * @return 부모 댓글 목록
     */
    fun findParentCommentsIncludingDeletedWithConditions(
        postId: UUID,
        cursor: CommentCursor?,
        size: Int,
        sortType: CommentSortType,
    ): List<Comment>

    /**
     * 삭제된 댓글을 포함해 대댓글 목록을 조회합니다. (depth=1)
     *
     * @param parentId 부모 댓글 ID
     * @param cursor 커서 (null이면 첫 페이지)
     * @param size 페이지 크기
     * @param sortType 정렬 타입
     * @return 대댓글 목록
     */
    fun findRepliesIncludingDeletedWithConditions(
        parentId: UUID,
        cursor: CommentCursor?,
        size: Int,
        sortType: CommentSortType,
    ): List<Comment>
}
