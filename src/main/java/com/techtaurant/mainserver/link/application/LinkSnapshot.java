package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import java.time.Instant;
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
public class LinkSnapshot {
    @NonNull
    String title;

    @NonNull
    String url;

    @NonNull
    String summary;

    @NonNull
    Instant createdAt;

    public LinkFailedJobDraft toFailedJobDraft() {
        return LinkFailedJobDraft.builder()
                .articleUrl(LinkCrawlFailedJob.truncateUrl(url))
                .build();
    }
}
