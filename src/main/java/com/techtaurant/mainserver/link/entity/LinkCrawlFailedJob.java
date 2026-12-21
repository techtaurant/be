package com.techtaurant.mainserver.link.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 배치가 끝내 수집하지 못한 아티클 URL 하나를 나타낸다.
 * 소유자가 배치이므로 같은 URL이 여러 실행에서 실패해도 행은 하나이고 재시도 횟수가 누적된다.
 * lastRun은 마지막으로 이 URL을 실패시킨 실행이며, 그 실행 이력이 삭제되면 비어 있다.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCrawlFailedJob extends EntityBase {
    public static final int URL_MAX_LENGTH = Link.URL_MAX_LENGTH;

    @NonNull
    private LinkCrawlBatch batch;

    @NonNull
    private String articleUrl;

    private int errorStatusCode;

    @NonNull
    private String errorMessage;

    @Builder.Default
    private int failureCount = 1;

    private Instant resolvedAt;

    @Builder.Default
    @NonNull
    private Instant lastFailedAt = Instant.now();

    private LinkCrawlRun lastRun;

    public static String truncateUrl(String url) {
        return url.substring(0, Math.min(URL_MAX_LENGTH, url.length()));
    }
}
