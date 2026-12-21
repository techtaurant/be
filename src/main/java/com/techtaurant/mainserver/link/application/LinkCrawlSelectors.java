package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlSelectors {
    @NonNull
    String itemSelector;

    @NonNull
    String articleLinkSelector;

    @NonNull
    String titleSelector;

    String summarySelector;

    String createdAtSelectors;

    public static LinkCrawlSelectors from(LinkCrawlBatch batch) {
        return LinkCrawlSelectors.builder()
                .itemSelector(batch.getItemSelector())
                .articleLinkSelector(batch.getArticleLinkSelector())
                .titleSelector(batch.getTitleSelector())
                .summarySelector(batch.getSummarySelector())
                .createdAtSelectors(batch.getCreatedAtSelectors())
                .build();
    }
}
