package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.application.PostWithSortValue;
import com.techtaurant.mainserver.post.dto.PostCursor;
import com.techtaurant.mainserver.post.dto.PostForSitemap;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 게시물 동적 쿼리를 위한 커스텀 Repository
 */
public interface PostRepositoryCustom {
    Post save(Post post);

    Post saveAndFlush(Post post);

    List<Post> saveAll(Iterable<Post> posts);

    List<Post> saveAllAndFlush(Iterable<Post> posts);

    void delete(Post post);

    void deleteAll(Iterable<Post> posts);

    void deleteAll();

    void deleteAllInBatch();

    List<Post> findAll();

    Post getReferenceById(UUID id);

    /**
     * 게시물의 썸네일 첨부만 갱신합니다.
     * 첨부 확정 이후에 썸네일을 써야 하는 생성 경로에서 게시물 전체를 다시 저장하지 않기 위해 사용합니다.
     *
     * @param postId 게시물 ID
     * @param thumbnailAttachmentId 썸네일로 사용할 attachmentId, 없으면 null
     */
    Instant updateThumbnailImage(UUID postId, UUID thumbnailAttachmentId);

    void incrementViewCount(UUID postId);

    void incrementLikeCount(UUID postId);

    void decrementLikeCount(UUID postId);

    void incrementCommentCount(UUID postId);

    void decrementCommentCount(UUID postId);

    Optional<Post> findById(UUID id);

    List<Post> findAllById(Iterable<UUID> ids);

    boolean existsById(UUID id);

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
     * @return 실제 정렬값을 포함한 게시물 목록
     */
    List<PostWithSortValue> findPostsWithConditions(
            PostCursor cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID authorId,
            List<PostStatusEnum> statuses,
            UUID categoryId,
            UUID visibleToUserId,
            List<UUID> tagIds,
            UUID viewerId,
            String keyword);

    Post findPostDetailByIdForViewer(UUID postId, UUID viewerId);

    List<Post> findAllByAuthorId(UUID authorId);

    Post findPostDetailById(UUID postId);

    List<Post> findDraftsByAuthorWithCursor(UUID authorId, Instant cursorUpdatedAt, UUID cursorId, int limit);

    List<Post> findDraftsByAuthorFirstPage(UUID authorId, int limit);

    Post findPostByIdWithAuthor(UUID postId);

    Post findPostByIdWithAuthorForUpdate(UUID postId);

    /**
     * 사이트맵에 필요한 PUBLISHED 게시글 ID와 실제 수정 시각만 ID 순서로 조회합니다.
     * 본문과 연관 엔티티는 조회하지 않으며, 마지막 ID 이후를 청크 단위로 반환합니다.
     *
     * @param afterId 직전 청크의 마지막 ID. 첫 조회는 null
     * @param limit 청크당 최대 조회 개수
     */
    List<PostForSitemap> findPostsForSitemap(UUID afterId, int limit);

    List<Post> findPublishedPostsByIdIn(List<UUID> postIds);

    List<Post> findStaleDrafts(Instant before, int limit, UUID authorId);
}
