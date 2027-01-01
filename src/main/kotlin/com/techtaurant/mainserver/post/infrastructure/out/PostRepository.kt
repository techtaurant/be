package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.application.PostWithSortValue
import com.techtaurant.mainserver.post.dto.PostCursor
import com.techtaurant.mainserver.post.dto.PostForMessageSummary
import com.techtaurant.mainserver.post.dto.PostForSitemap
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostPublishTarget
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.time.Instant
import java.util.Optional
import java.util.UUID

interface PostRepository {
    fun save(post: Post): Post

    fun saveAndFlush(post: Post): Post

    fun saveAll(posts: Iterable<Post>): List<Post>

    fun saveAllAndFlush(posts: Iterable<Post>): List<Post>

    fun delete(post: Post)

    fun deleteAll(posts: Iterable<Post>)

    fun deleteAll()

    fun deleteAllInBatch()

    fun findAll(): List<Post>

    fun getReferenceById(id: UUID): Post

    /**
     * 게시물의 썸네일 첨부만 갱신합니다.
     * 첨부 확정 이후에 썸네일을 써야 하는 생성 경로에서 게시물 전체를 다시 저장하지 않기 위해 사용합니다.
     *
     * @param postId 게시물 ID
     * @param thumbnailAttachmentId 썸네일로 사용할 attachmentId, 없으면 null
     */
    fun updateThumbnailImage(
        postId: UUID,
        thumbnailAttachmentId: UUID?,
    ): Instant

    /**
     * 게시물의 조회수를 원자적으로 1 증가시킵니다.
     *
     * flushAutomatically: 쿼리 실행 '전' 쓰기 지연 저장소의 변경사항을 DB에 반영(동기화).
     * clearAutomatically: 쿼리 실행 '후' 1차 캐시를 비워, 이후 조회 시 DB의 최신 값을 보장.
     *
     * clearAutomatically = false 이유:
     * 트랜잭션 내 다른 엔티티의 영속성(Lazy Loading 등)을 유지해야 하거나,
     * 업데이트 후 재조회가 불필요하여 불필요한 캐시 초기화/재조회 비용을 아끼기 위함.
     *
     * @param postId 조회수를 증가시킬 게시물 ID
     */
    fun incrementViewCount(postId: UUID)

    /**
     * 게시물의 좋아요수를 원자적으로 1 증가시킵니다.
     *
     * flushAutomatically: 쿼리 실행 '전' 쓰기 지연 저장소의 변경사항을 DB에 반영(동기화).
     * clearAutomatically: 쿼리 실행 '후' 1차 캐시를 비워, 이후 조회 시 DB의 최신 값을 보장.
     *
     * clearAutomatically = false 이유:
     * 트랜잭션 내 다른 엔티티의 영속성(Lazy Loading 등)을 유지해야 하거나,
     * 업데이트 후 재조회가 불필요하여 불필요한 캐시 초기화/재조회 비용을 아끼기 위함.
     *
     * @param postId 좋아요수를 증가시킬 게시물 ID
     */
    fun incrementLikeCount(postId: UUID)

    /**
     * 게시물의 좋아요수를 원자적으로 1 감소시킵니다.
     *
     * flushAutomatically: 쿼리 실행 '전' 쓰기 지연 저장소의 변경사항을 DB에 반영(동기화).
     * clearAutomatically: 쿼리 실행 '후' 1차 캐시를 비워, 이후 조회 시 DB의 최신 값을 보장.
     *
     * clearAutomatically = false 이유:
     * 트랜잭션 내 다른 엔티티의 영속성(Lazy Loading 등)을 유지해야 하거나,
     * 업데이트 후 재조회가 불필요하여 불필요한 캐시 초기화/재조회 비용을 아끼기 위함.
     *
     * @param postId 좋아요수를 감소시킬 게시물 ID
     */
    fun decrementLikeCount(postId: UUID)

    /**
     * 게시물의 댓글수를 원자적으로 1 증가시킵니다.
     *
     * flushAutomatically: 쿼리 실행 '전' 쓰기 지연 저장소의 변경사항을 DB에 반영(동기화).
     * clearAutomatically: 쿼리 실행 '후' 1차 캐시를 비워, 이후 조회 시 DB의 최신 값을 보장.
     *
     * clearAutomatically = false 이유:
     * 트랜잭션 내 다른 엔티티의 영속성(Lazy Loading 등)을 유지해야 하거나,
     * 업데이트 후 재조회가 불필요하여 불필요한 캐시 초기화/재조회 비용을 아끼기 위함.
     *
     *
     * @param postId 댓글수를 증가시킬 게시물 ID
     */
    fun incrementCommentCount(postId: UUID)

    /**
     * 게시물의 댓글수를 원자적으로 1 감소시킵니다.
     *
     * @param postId 댓글수를 감소시킬 게시물 ID
     */
    fun decrementCommentCount(postId: UUID)

    fun findById(id: UUID): Optional<Post>

    fun findAllById(ids: Iterable<UUID>): List<Post>

    fun existsById(id: UUID): Boolean

    fun existsByIdForKeyShare(id: UUID): Boolean

    /**
     * 동적 조건으로 게시물 목록 조회
     *
     * @param cursor 커서 (null이면 첫 페이지)
     * @param size 페이지 크기
     * @param period 기간 필터
     * @param sortType 정렬 타입
     * @param authorId 작성자 ID 필터 (null이면 미적용)
     * @param statuses 게시물 상태 필터 (null이면 PUBLISHED만 조회)
     * @param categoryId 카테고리 ID 필터 (null이면 미적용)
     * @param visibleToUserId PUBLISHED + 해당 사용자의 PRIVATE 게시물 조회 (null이면 미적용, statuses보다 우선)
     * @param tagIds 태그 UUID 필터 (여러 개 전달 시 OR 조건)
     * @param keyword 제목 또는 본문 부분 일치 검색어 (null이면 미적용, 대소문자 무시)
     * @param organizationId 발행 조직 ID 필터 (null이면 미적용)
     * @param publishTarget authorId 사용자의 발행 대상 필터 (null이면 미적용, statuses와 visibleToUserId 대신 viewerId에게 보이는 글만 조회)
     * @return 실제 정렬값을 포함한 게시물 목록
     */
    fun findPostsWithConditions(
        cursor: PostCursor?,
        size: Int,
        period: PostPeriod,
        sortType: PostSortType,
        authorId: UUID? = null,
        statuses: List<PostStatusEnum>? = null,
        categoryId: UUID? = null,
        visibleToUserId: UUID? = null,
        tagIds: List<UUID>? = null,
        viewerId: UUID? = null,
        keyword: String? = null,
        organizationId: UUID? = null,
        publishTarget: PostPublishTarget? = null,
    ): List<PostWithSortValue>

    fun countVisiblePostsByOrganizationIds(
        organizationIds: List<UUID>,
        viewerId: UUID?,
    ): Map<UUID, Long>

    fun countVisiblePostsByUserId(
        userId: UUID,
        viewerId: UUID?,
    ): Map<PostPublishTarget, Long>

    fun countVisiblePostsByTagId(
        tagId: UUID,
        viewerId: UUID?,
    ): Long

    fun findPostDetailByIdForViewer(
        postId: UUID,
        viewerId: UUID?,
    ): Post?

    /** 계정 삭제에 필요한 작성자의 글을 ID 오름차순으로 잠그고 같은 순서로 반환합니다. */
    fun findAllByAuthorId(authorId: UUID): List<Post>

    /**
     * 게시물 상세 조회
     * author, tags, pictures, category를 JOIN FETCH하여 N+1 문제 방지
     * 모든 상태의 게시물을 조회하며, 권한 검증은 Service 레이어에서 수행
     *
     * @param postId 게시물 ID
     * @return 게시물 엔티티 (없으면 null)
     */
    fun findPostDetailById(postId: UUID): Post?

    /**
     * 커서 기반 DRAFT 게시물 목록 조회
     * 최근 수정일 기준 내림차순 정렬
     * 커서가 없으면 첫 페이지를 조회하고, 커서가 있으면 해당 커서 이후 데이터를 조회합니다.
     *
     * @param authorId 작성자 ID
     * @param cursorUpdatedAt 커서 updatedAt (없으면 첫 페이지)
     * @param cursorId 커서 ID (updatedAt이 같을 때 구분용)
     * @param limit 조회 개수
     * @return DRAFT 게시물 리스트
     */
    fun findDraftsByAuthorWithCursor(
        authorId: UUID,
        cursorUpdatedAt: Instant,
        cursorId: UUID,
        limit: Int,
    ): List<Post>

    /**
     * 커서 없이 DRAFT 게시물 첫 페이지 조회
     *
     * @param authorId 작성자 ID
     * @param limit 조회 개수
     * @return DRAFT 게시물 리스트
     */
    fun findDraftsByAuthorFirstPage(
        authorId: UUID,
        limit: Int,
    ): List<Post>

    /**
     * 게시물 조회 with author (권한 검증용)
     * 상태 필터 없이 조회하여 Service에서 권한 검증
     *
     * @param postId 게시물 ID
     * @return 게시물 엔티티 (없으면 null)
     */
    fun findPostByIdWithAuthor(postId: UUID): Post?

    /**
     * 게시물 수정 트랜잭션 동안 같은 게시물의 동시 수정을 직렬화합니다.
     *
     * @param postId 게시물 ID
     * @return 작성자 정보를 포함한 게시물, 없으면 null
     */
    fun findPostByIdWithAuthorForUpdate(postId: UUID): Post?

    fun findPostByIdWithAuthorForNoKeyUpdate(postId: UUID): Post?

    /**
     * 사이트맵에 필요한 PUBLISHED 게시글 ID와 실제 수정 시각만 ID 순서로 조회합니다.
     * 본문과 연관 엔티티는 조회하지 않으며, 마지막 ID 이후를 청크 단위로 반환합니다.
     *
     * @param afterId 직전 청크의 마지막 ID. 첫 조회는 null
     * @param limit 청크당 최대 조회 개수
     */
    fun findPostsForSitemap(
        afterId: UUID?,
        limit: Int,
    ): List<PostForSitemap>

    /**
     * 메시지에 실을 글 요약에 필요한 값만 조회합니다. 상태와 관계없이 조회하며, 볼 수 있는 글인지는 호출부가 확인합니다.
     * 본문은 통째로 읽지 않고 앞부분, 글자 수, 본문에 나온 순서대로의 첨부 ID만 읽습니다.
     */
    fun findPostsForMessageSummary(postIds: Collection<UUID>): List<PostForMessageSummary>

    /**
     * 공개 가능한 게시물 목록을 ID 목록으로 조회합니다.
     *
     * @param postIds 게시물 ID 목록
     * @return PUBLISHED 상태의 게시물 목록
     */
    fun findPublishedPostsByIdIn(postIds: List<UUID>): List<Post>

    /**
     * 보관 기간이 지난 DRAFT 게시물을 ID 오름차순으로 잠그고 같은 순서로 반환합니다.
     *
     * @param before 기준 시각 (이 시각 이전에 수정된 DRAFT 반환)
     * @param limit 조회 개수
     * @param authorId 작성자 ID (null이면 작성자를 가리지 않음)
     * @return 만료된 DRAFT 게시물 리스트
     */
    fun findStaleDrafts(
        before: Instant,
        limit: Int,
        authorId: UUID?,
    ): List<Post>
}
