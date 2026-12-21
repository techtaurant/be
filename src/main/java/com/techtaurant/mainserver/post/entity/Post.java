package com.techtaurant.mainserver.post.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.user.entity.User;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 게시물 엔티티
 */
@Getter
@Setter
@Builder
public class Post extends EntityBase implements TaggedContent {
    private static final Pattern ATTACHMENT_ID_PATTERN =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** 게시물 제목 (최대 200자) */
    @NonNull
    private String title;

    /** 게시물 본문 (TEXT 타입, 제한 없음) */
    @NonNull
    private String content;

    /** 작성자 (User와 N:1 관계) */
    @NonNull
    private User author;

    /** 카테고리 (Category와 N:1 관계) */
    private Category category;

    /** 태그 목록 (ManyToMany) */
    @Builder.Default
    @NonNull
    private Set<Tag> tags = new LinkedHashSet<>();

    /** 조회수 (이벤트 발생 시 원자적 증분) */
    private long viewCount;

    /** 좋아요수 (이벤트 발생 시 원자적 증분) */
    private long likeCount;

    /** 댓글수 (이벤트 발생 시 원자적 증분) */
    private long commentCount;

    /** 게시물 썸네일 이미지 attachment ID */
    private UUID thumbnailImage;

    /** 게시물 상태 (DRAFT: 임시저장, PUBLISHED: 발행, PRIVATE: 비공개) */
    @Builder.Default
    @NonNull
    private PostStatusEnum status = PostStatusEnum.PUBLISHED;

    private Post(
            @NonNull String title,
            @NonNull String content,
            @NonNull User author,
            Category category,
            @NonNull Set<Tag> tags,
            long viewCount,
            long likeCount,
            long commentCount,
            UUID thumbnailImage,
            @NonNull PostStatusEnum status) {
        this.title = title;
        this.content = content;
        this.author = author;
        this.category = category;
        this.tags = tags;
        this.viewCount = viewCount;
        this.likeCount = likeCount;
        this.commentCount = commentCount;
        this.thumbnailImage = thumbnailImage;
        this.status = status;
        validateTagCount();
    }

    /**
     * 본문이 참조하는 첨부 ID를 본문에 등장한 순서대로 반환합니다.
     * 첨부 유지 판정과 썸네일 fallback이 모두 이 목록을 기준으로 동작하므로,
     * 본문에서 참조가 사라진 첨부는 요청 목록에 남아 있어도 유지 대상이 아닙니다.
     */
    public List<UUID> referencedAttachmentIds() {
        return ATTACHMENT_ID_PATTERN
                .matcher(content)
                .results()
                .map(match -> UUID.fromString(match.group()))
                .distinct()
                .toList();
    }
}
