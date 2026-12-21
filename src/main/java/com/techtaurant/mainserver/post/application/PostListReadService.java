package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.post.dto.CategoryResponse;
import com.techtaurant.mainserver.post.dto.DraftListItemResponse;
import com.techtaurant.mainserver.post.dto.PostCursor;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.dto.PostListTagResponse;
import com.techtaurant.mainserver.post.dto.PostMetadataResponse;
import com.techtaurant.mainserver.post.dto.PostViewerStateResponse;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import com.techtaurant.mainserver.user.entity.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 게시물 목록 조회 서비스
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PostListReadService {
    private static final int POST_LIST_CONTENT_MAX_LENGTH = 2000;

    // 목록 조회가 정리까지 떠안으므로, 밀린 물량이 많은 사용자의 응답이 그만큼 느려지지 않도록 상한을 둔다.
    // 이 상한을 넘긴 나머지는 정리 배치가 회수한다.
    private static final int MAX_EXPIRED_DRAFT_DELETE_COUNT_PER_REQUEST = 100;

    private static final Logger log = LoggerFactory.getLogger(PostListReadService.class);

    private final PostRepository postRepository;
    private final PostMetadataReadService postMetadataReadService;
    private final PostViewerStateReadService postViewerStateReadService;
    private final UserProfileImageResolver userProfileImageResolver;
    private final ExpiredDraftCleanupService expiredDraftCleanupService;

    /**
     * 게시물 목록을 커서 기반 페이지네이션으로 조회
     *
     * authorId 지정 시 해당 사용자의 게시물만 조회하며, 본인 조회 시 PUBLISHED/PRIVATE 포함, 타인 조회 시 PUBLISHED만 반환.
     * authorId 미지정 시 전체 게시물 조회하며, open-api 목록에서는 DRAFT를 제외합니다.
     *
     * @param cursor 이전 응답의 nextCursor (null이면 첫 페이지)
     * @param size 페이지 크기
     * @param period 기간 필터 (WEEK, MONTH, YEAR, ALL)
     * @param sortType 정렬 기준 (LATEST, UPDATED, VIEW, LIKE, COMMENT)
     * @param currentUserId 현재 로그인 사용자 ID (비회원이면 null)
     * @param authorId 작성자 필터 (null이면 전체 조회)
     * @param categoryId 카테고리 필터 (null이면 전체, authorId 지정 시에만 적용)
     * @param tagIds 태그 UUID 필터 (여러 개 전달 시 OR 조건)
     * @param keyword 제목 또는 본문 부분 일치 검색어 (null이면 미적용)
     * @return 커서 기반 페이지 응답
     */
    public CursorPageResponse<PostListItemResponse> getPosts(
            String cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID currentUserId,
            UUID authorId,
            UUID categoryId,
            List<UUID> tagIds,
            String keyword) {
        CursorPageResponse<Post> postPage =
                getPostPage(cursor, size, period, sortType, currentUserId, authorId, categoryId, tagIds, keyword);
        List<Post> content = postPage.getContent();

        Map<UUID, PostMetadataResponse> metadataByPostId = new LinkedHashMap<>();
        for (PostMetadataResponse metadata : postMetadataReadService.getPostMetadataForPosts(content)) {
            metadataByPostId.put(metadata.getPostId(), metadata);
        }
        List<PostViewerStateResponse> viewerStates = currentUserId == null
                ? null
                : postViewerStateReadService.getPostViewerStatesForPosts(currentUserId, content);
        Map<UUID, PostViewerStateResponse> viewerStateByPostId = new LinkedHashMap<>();
        if (viewerStates != null) {
            for (PostViewerStateResponse viewerState : viewerStates) {
                viewerStateByPostId.put(viewerState.getPostId(), viewerState);
            }
        }
        Map<UUID, User> distinctAuthorById = new LinkedHashMap<>();
        for (Post post : content) {
            distinctAuthorById.putIfAbsent(post.getAuthor().getId(), post.getAuthor());
        }
        Map<UUID, String> authorProfileImageUrlByUserId =
                userProfileImageResolver.resolve(new ArrayList<>(distinctAuthorById.values()));

        return CursorPageResponse.<PostListItemResponse>builder()
                .content(content.stream()
                        .map(post -> {
                            UUID postId = Objects.requireNonNull(post.getId());
                            PostMetadataResponse metadata = metadataByPostId.get(postId);
                            if (metadata == null) {
                                throw new NoSuchElementException("Key " + postId + " is missing in the map.");
                            }
                            String resolvedAuthorProfileImageUrl = authorProfileImageUrlByUserId.get(
                                    post.getAuthor().getId());
                            return convertToResponse(
                                    post,
                                    metadata,
                                    viewerStateByPostId.get(postId),
                                    resolvedAuthorProfileImageUrl == null
                                            ? post.getAuthor().getFallbackProfileImageUrl()
                                            : resolvedAuthorProfileImageUrl);
                        })
                        .toList())
                .nextCursor(postPage.getNextCursor())
                .hasNext(postPage.getHasNext())
                .size(postPage.getSize())
                .build();
    }

    public CursorPageResponse<PostListItemResponse> getPosts(
            String cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID currentUserId,
            UUID authorId,
            UUID categoryId) {
        return getPosts(cursor, size, period, sortType, currentUserId, authorId, categoryId, null, null);
    }

    private CursorPageResponse<Post> getPostPage(
            String cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID currentUserId,
            UUID authorId,
            UUID categoryId,
            List<UUID> tagIds,
            String keyword) {
        PostCursor postCursor = cursor == null ? null : PostCursor.decode(cursor);
        List<UUID> normalizedTagIds = normalizeTagIds(tagIds);

        if (cursor != null && postCursor == null) {
            return emptyPostPage();
        }

        PostVisibilityScope visibilityScope = PostVisibilityScope.from(currentUserId, authorId);
        List<PostWithSortValue> sortedPosts = postRepository.findPostsWithConditions(
                postCursor,
                size + 1,
                period,
                sortType,
                visibilityScope.getAuthorId(),
                visibilityScope.getStatuses(),
                visibilityScope.categoryIdOrNull(categoryId),
                visibilityScope.getVisibleToUserId(),
                normalizedTagIds,
                visibilityScope.getViewerId(),
                keyword);
        boolean hasNext = sortedPosts.size() > size;
        List<PostWithSortValue> contentWithSortValues =
                sortedPosts.stream().limit(size).toList();
        List<Post> content =
                contentWithSortValues.stream().map(PostWithSortValue::getPost).toList();

        String nextCursor;
        if (hasNext && !contentWithSortValues.isEmpty()) {
            nextCursor = createPostCursor(contentWithSortValues.get(contentWithSortValues.size() - 1), sortType)
                    .encode();
        } else {
            nextCursor = null;
        }

        return CursorPageResponse.<Post>builder()
                .content(content)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(content.size())
                .build();
    }

    private PostCursor createPostCursor(PostWithSortValue sortedPost, PostSortType sortType) {
        return PostCursor.from(sortedPost.getPost(), sortType, sortedPost.getSortValue());
    }

    private CursorPageResponse<Post> emptyPostPage() {
        return CursorPageResponse.<Post>builder()
                .content(Collections.emptyList())
                .nextCursor(null)
                .hasNext(false)
                .size(0)
                .build();
    }

    private List<UUID> normalizeTagIds(List<UUID> tagIds) {
        List<UUID> normalizedTagIds =
                tagIds == null ? null : tagIds.stream().distinct().toList();

        if (normalizedTagIds == null || normalizedTagIds.isEmpty()) {
            return null;
        }
        return normalizedTagIds;
    }

    /**
     * 현재 사용자의 DRAFT 게시물 목록을 커서 기반으로 조회합니다.
     * 최근 수정일 기준 내림차순으로 정렬됩니다.
     *
     * @param userId 사용자 ID
     * @param cursor 커서 문자열 (형식: "updatedAt_id", 없으면 첫 페이지)
     * @param size 페이지 크기
     * @return DRAFT 게시물 목록 커서 페이지
     */
    // 만료 임시저장 정리가 자기 트랜잭션에서 돌기 때문에, 이 메서드가 트랜잭션을 열면
    // 요청 하나가 커넥션 두 개를 동시에 잡는다. 단일 조회 쿼리와 순수 매핑뿐이라 트랜잭션이 필요 없다.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CursorPageResponse<DraftListItemResponse> getMyDrafts(UUID userId, String cursor, int size) {
        deleteExpiredDraftsBeforeListing(userId);

        List<Post> posts;
        if (cursor == null) {
            posts = postRepository.findDraftsByAuthorFirstPage(userId, size + 1);
        } else {
            DraftCursor draftCursor = parseDraftCursor(cursor);
            posts = postRepository.findDraftsByAuthorWithCursor(
                    userId, draftCursor.getUpdatedAt(), draftCursor.getId(), size + 1);
        }

        boolean hasNext = posts.size() > size;
        List<DraftListItemResponse> content =
                posts.stream().limit(size).map(DraftListItemResponse::from).toList();
        String nextCursor;
        if (hasNext) {
            Post lastPost = posts.get(size - 1);
            nextCursor = encodeDraftCursor(lastPost.getUpdatedAt(), Objects.requireNonNull(lastPost.getId()));
        } else {
            nextCursor = null;
        }

        return CursorPageResponse.<DraftListItemResponse>builder()
                .content(content)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(content.size())
                .build();
    }

    @Value
    @Builder
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class DraftCursor {
        @NonNull
        Instant updatedAt;

        @NonNull
        UUID id;
    }

    private DraftCursor parseDraftCursor(String cursor) {
        String[] parts = cursor.split("_", -1);
        UUID id = UUID.fromString(parts[1]);
        return DraftCursor.builder()
                .updatedAt(parseCursorInstant(parts[0]))
                .id(id)
                .build();
    }

    private Instant parseCursorInstant(String value) {
        try {
            return Instant.ofEpochMilli(Long.parseLong(value));
        } catch (NumberFormatException e) {
            return Instant.parse(value);
        }
    }

    /**
     * 목록을 내려주기 전에 그 사용자의 만료 임시저장을 정리합니다.
     * 정리 배치가 같은 대상을 다시 지우므로, 여기서 실패하면 목록 응답을 막는 대신 로그만 남기고 넘어갑니다.
     *
     * @param userId 사용자 ID
     */
    private void deleteExpiredDraftsBeforeListing(UUID userId) {
        try {
            expiredDraftCleanupService.deleteExpiredDrafts(MAX_EXPIRED_DRAFT_DELETE_COUNT_PER_REQUEST, userId);
        } catch (Exception e) {
            log.error("Failed to delete expired drafts of user {}", userId, e);
        }
    }

    private String encodeDraftCursor(Instant updatedAt, UUID id) {
        return updatedAt + "_" + id;
    }

    /**
     * Post 엔티티를 PostListItemResponse DTO로 변환합니다.
     * 썸네일 URL과 읽음 여부를 계산하여 포함합니다.
     *
     * @param post 게시물 엔티티
     * @return 응답 DTO
     */
    private PostListItemResponse convertToResponse(
            Post post,
            PostMetadataResponse metadata,
            PostViewerStateResponse viewerState,
            String authorProfileImageUrl) {
        Category category = post.getCategory();
        return PostListItemResponse.builder()
                .id(Objects.requireNonNull(post.getId()))
                .title(post.getTitle())
                .content(post.getContent()
                        .substring(
                                0,
                                Math.min(
                                        POST_LIST_CONTENT_MAX_LENGTH,
                                        post.getContent().length())))
                .authorId(Objects.requireNonNull(post.getAuthor().getId()))
                .authorName(post.getAuthor().getName())
                .authorProfileImageUrl(authorProfileImageUrl)
                .thumbnailUrl(metadata.getThumbnailUrl())
                .category(category == null ? null : CategoryResponse.from(category))
                .isRead(viewerState != null && viewerState.getIsRead())
                .tags(post.getTags().stream().map(PostListTagResponse::from).toList())
                .viewCount(metadata.getViewCount())
                .likeCount(metadata.getLikeCount())
                .commentCount(metadata.getCommentCount())
                .status(metadata.getStatus())
                .createdAt(post.getCreatedAt())
                .updatedAt(post.getUpdatedAt())
                .build();
    }
}
