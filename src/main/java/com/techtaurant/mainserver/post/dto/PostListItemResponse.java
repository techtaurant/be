package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "게시물 목록 아이템")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostListItemResponse {
    @Schema(description = "게시물 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "게시물 제목", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String title;

    @Schema(description = "게시물 내용 일부 (최대 2000자)", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String content;

    @Schema(description = "작성자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID authorId;

    @Schema(description = "작성자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String authorName;

    @Schema(description = "작성자 프로필 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String authorProfileImageUrl;

    @Schema(description = "게시물 썸네일 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String thumbnailUrl;

    @Schema(description = "게시물 카테고리")
    CategoryResponse category;

    @Schema(description = "로그인한 사용자가 읽은 게시물인지 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isRead;

    @Schema(description = "태그 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<PostListTagResponse> tags;

    @Schema(description = "조회수", requiredMode = Schema.RequiredMode.REQUIRED)
    long viewCount;

    @Schema(description = "좋아요수", requiredMode = Schema.RequiredMode.REQUIRED)
    long likeCount;

    @Schema(description = "댓글수", requiredMode = Schema.RequiredMode.REQUIRED)
    long commentCount;

    @Schema(
            description = "게시물 상태 (DRAFT: 임시저장, PUBLISHED: 발행, PRIVATE: 비공개)",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    PostStatusEnum status;

    @Schema(description = "작성일", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "최종 수정일", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant updatedAt;

    /**
     * @deprecated PostListReadService.convertToResponse()를 사용하세요.
     * 이 메서드는 썸네일과 읽음 여부를 처리하지 않습니다.
     */
    @Deprecated
    public static PostListItemResponse from(Post post, String authorProfileImageUrl) {
        Category category = post.getCategory();
        return PostListItemResponse.builder()
                .id(Objects.requireNonNull(post.getId()))
                .title(post.getTitle())
                .content(post.getContent()
                        .substring(0, Math.min(2000, post.getContent().length())))
                .authorId(Objects.requireNonNull(post.getAuthor().getId()))
                .authorName(post.getAuthor().getName())
                .authorProfileImageUrl(authorProfileImageUrl)
                .thumbnailUrl("")
                .category(category == null ? null : CategoryResponse.from(category))
                .isRead(false)
                .tags(post.getTags().stream().map(PostListTagResponse::from).toList())
                .viewCount(post.getViewCount())
                .likeCount(post.getLikeCount())
                .commentCount(post.getCommentCount())
                .status(post.getStatus())
                .createdAt(post.getCreatedAt())
                .updatedAt(post.getUpdatedAt())
                .build();
    }
}
