package com.techtaurant.mainserver.link.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.entity.TaggedContent;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
public class Link extends EntityBase implements TaggedContent {
    public static final int TITLE_MAX_LENGTH = 200;
    public static final int URL_MAX_LENGTH = 2048;

    @NonNull
    private String title;

    @NonNull
    private String url;

    @Setter
    @NonNull
    private String summary;

    @Setter
    @NonNull
    private Set<Tag> tags;

    @Setter
    private long viewCount;

    @Setter
    private long likeCount;

    // createdAt은 이 클래스의 필드가 아니라 EntityBase의 값이라 생성자에 builder를 붙인다. Kotlin처럼 createdAt 기본값을 updatedAt보다 먼저 계산하도록
    // EntityBase의 createdAt 생성자로 넘긴다.
    @Builder
    private Link(
            @NonNull String title,
            @NonNull String url,
            @NonNull String summary,
            Set<Tag> tags,
            long viewCount,
            long likeCount,
            Instant createdAt) {
        super(createdAt == null ? Instant.now() : createdAt);
        this.title = title;
        this.url = url;
        this.summary = summary;
        this.tags = tags == null ? new LinkedHashSet<>() : tags;
        this.viewCount = viewCount;
        this.likeCount = likeCount;

        validateTitle(title);
        validateUrl(url);
        validateTagCount();
    }

    public void setTitle(String value) {
        validateTitle(value);
        this.title = value;
    }

    public void setUrl(String value) {
        validateUrl(value);
        this.url = value;
    }

    public static void validateTitle(String title) {
        if (title.length() > TITLE_MAX_LENGTH) {
            throw new IllegalArgumentException("링크 제목은 " + TITLE_MAX_LENGTH + "자를 초과할 수 없습니다");
        }
    }

    public static void validateUrl(String url) {
        if (url.length() > URL_MAX_LENGTH) {
            throw new IllegalArgumentException("링크 URL은 " + URL_MAX_LENGTH + "자를 초과할 수 없습니다");
        }
    }
}
