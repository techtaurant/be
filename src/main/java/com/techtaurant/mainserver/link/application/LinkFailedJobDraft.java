package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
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
public class LinkFailedJobDraft {
    @NonNull
    String articleUrl;

    public LinkFailedJobDraft toPersistableFailedJobDraft() {
        return toBuilder()
                .articleUrl(LinkCrawlFailedJob.truncateUrl(articleUrl))
                .build();
    }
}
