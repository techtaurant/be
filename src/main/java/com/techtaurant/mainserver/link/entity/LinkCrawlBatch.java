package com.techtaurant.mainserver.link.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.user.entity.User;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
public class LinkCrawlBatch extends EntityBase {
    @NonNull
    private User companyUser;

    @NonNull
    private String name;

    @NonNull
    private String baseUrl;

    @NonNull
    private String pageUriTemplate;

    @NonNull
    private String itemSelector;

    @NonNull
    private String articleLinkSelector;

    @NonNull
    private String titleSelector;

    private String summarySelector;

    private String createdAtSelectors;

    private String tagNames;

    @NonNull
    private String cronExpression;

    private int startPage;

    private int endPage;

    private boolean active;

    private Instant lastTriggeredAt;

    // endPage의 기본값이 startPage라서 @Builder.Default로는 표현할 수 없다. 그래서 builder를 생성자에 붙이고, 넘어오지 않은 값(null)의 기본값을 여기서 채운다.
    @Builder
    private LinkCrawlBatch(
            @NonNull User companyUser,
            @NonNull String name,
            @NonNull String baseUrl,
            @NonNull String pageUriTemplate,
            @NonNull String itemSelector,
            @NonNull String articleLinkSelector,
            @NonNull String titleSelector,
            String summarySelector,
            String createdAtSelectors,
            String tagNames,
            @NonNull String cronExpression,
            Integer startPage,
            Integer endPage,
            Boolean active,
            Instant lastTriggeredAt) {
        this.companyUser = companyUser;
        this.name = name;
        this.baseUrl = baseUrl;
        this.pageUriTemplate = pageUriTemplate;
        this.itemSelector = itemSelector;
        this.articleLinkSelector = articleLinkSelector;
        this.titleSelector = titleSelector;
        this.summarySelector = summarySelector;
        this.createdAtSelectors = createdAtSelectors;
        this.tagNames = tagNames;
        this.cronExpression = cronExpression;
        this.startPage = startPage == null ? 1 : startPage;
        this.endPage = endPage == null ? this.startPage : endPage;
        this.active = active == null || active;
        this.lastTriggeredAt = lastTriggeredAt;
    }
}
