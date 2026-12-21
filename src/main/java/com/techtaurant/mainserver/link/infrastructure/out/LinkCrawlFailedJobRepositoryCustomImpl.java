package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkCrawlBatches.LINK_CRAWL_BATCHES;
import static com.techtaurant.mainserver.jooq.tables.LinkCrawlFailedJobs.LINK_CRAWL_FAILED_JOBS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkCrawlFailedJobsRecord;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Result;
import org.jooq.impl.DSL;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkCrawlFailedJobRepositoryCustomImpl implements LinkCrawlFailedJobRepository {
    private final DSLContext dsl;
    private final LinkCrawlBatchRepository linkCrawlBatchRepository;
    private final LinkCrawlRunRepository linkCrawlRunRepository;

    @Override
    public Optional<LinkCrawlFailedJob> findById(UUID id) {
        LinkCrawlFailedJobsRecord record = dsl.selectFrom(LINK_CRAWL_FAILED_JOBS)
                .where(LINK_CRAWL_FAILED_JOBS.ID.eq(id))
                .fetchOne();
        return Optional.ofNullable(record == null ? null : toLinkCrawlFailedJob(record));
    }

    @Override
    public List<LinkCrawlFailedJob> findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(UUID runId) {
        return unresolvedJobs(runId);
    }

    @Override
    public List<LinkCrawlFailedJob> findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(
            UUID runId, Pageable pageable) {
        return unresolvedJobs(runId, pageable);
    }

    @Override
    public long countByLastRunIdAndResolvedAtIsNull(UUID runId) {
        return (long) dsl.fetchCount(
                LINK_CRAWL_FAILED_JOBS,
                LINK_CRAWL_FAILED_JOBS.LAST_RUN_ID.eq(runId).and(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull()));
    }

    @Override
    public List<LinkCrawlFailedJob> findRetryableAutomaticJobs(
            int maxFailureCount, Instant retryableBefore, Pageable pageable) {
        return dsl.select(Arrays.asList(LINK_CRAWL_FAILED_JOBS.fields()))
                .from(LINK_CRAWL_FAILED_JOBS)
                .join(LINK_CRAWL_BATCHES)
                .on(LINK_CRAWL_FAILED_JOBS.BATCH_ID.eq(LINK_CRAWL_BATCHES.ID))
                .where(LINK_CRAWL_FAILED_JOBS
                        .RESOLVED_AT_UTC
                        .isNull()
                        .and(LINK_CRAWL_BATCHES.ACTIVE.isTrue())
                        .and(LINK_CRAWL_FAILED_JOBS.FAILURE_COUNT.lt(maxFailureCount))
                        .and(LINK_CRAWL_FAILED_JOBS.LAST_FAILED_AT_UTC.le(
                                OffsetDateTime.ofInstant(retryableBefore, ZoneOffset.UTC))))
                .orderBy(LINK_CRAWL_FAILED_JOBS.CREATED_AT_UTC.asc())
                .limit(pageable.getPageSize())
                .offset(pageable.getOffset())
                .fetch()
                .map(record -> toLinkCrawlFailedJob(record.into(LINK_CRAWL_FAILED_JOBS)));
    }

    @Override
    public List<LinkCrawlFailedJob> findAllByBatchIdFilteredByResolution(UUID batchId, Boolean resolved) {
        LinkCrawlBatch batch = linkCrawlBatchRepository.findById(batchId).orElseThrow();
        Result<LinkCrawlFailedJobsRecord> records = dsl.selectFrom(LINK_CRAWL_FAILED_JOBS)
                .where(LINK_CRAWL_FAILED_JOBS.BATCH_ID.eq(batchId).and(resolvedCondition(resolved)))
                .orderBy(LINK_CRAWL_FAILED_JOBS.CREATED_AT_UTC.asc())
                .fetch();

        Set<UUID> lastRunIds = records.stream()
                .map(LinkCrawlFailedJobsRecord::getLastRunId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, LinkCrawlRun> runsById = findRunsById(lastRunIds);
        return records.map(record -> toLinkCrawlFailedJob(record, batch, runsById.get(record.getLastRunId())));
    }

    @Override
    public LinkCrawlFailedJob findByBatchIdAndArticleUrl(UUID batchId, String articleUrl) {
        LinkCrawlFailedJobsRecord record = dsl.selectFrom(LINK_CRAWL_FAILED_JOBS)
                .where(LINK_CRAWL_FAILED_JOBS
                        .BATCH_ID
                        .eq(batchId)
                        .and(LINK_CRAWL_FAILED_JOBS.ARTICLE_URL.eq(articleUrl)))
                .fetchOne();
        return record == null ? null : toLinkCrawlFailedJob(record);
    }

    @Override
    public Set<UUID> findRunIdsWithUnresolvedJobs(Collection<UUID> runIds) {
        if (runIds.isEmpty()) {
            return new LinkedHashSet<>();
        } else {
            return dsl
                    .selectDistinct(LINK_CRAWL_FAILED_JOBS.LAST_RUN_ID)
                    .from(LINK_CRAWL_FAILED_JOBS)
                    .where(LINK_CRAWL_FAILED_JOBS
                            .LAST_RUN_ID
                            .in(runIds)
                            .and(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull()))
                    .fetchSet(LINK_CRAWL_FAILED_JOBS.LAST_RUN_ID)
                    .stream()
                    .filter(Objects::nonNull)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
    }

    /**
     * 같은 배치의 같은 URL은 행 하나로 누적되므로, 읽고 나서 쓰지 않고 (batch_id, article_url) 충돌을 DB가 처리하게 한다.
     * 겹친 두 실행이 같은 URL을 처음 실패로 기록해도 유일성 위반으로 실행 전체가 롤백되지 않는다.
     */
    @Override
    public void recordFailure(
            UUID batchId,
            String articleUrl,
            UUID lastRunId,
            int errorStatusCode,
            String errorMessage,
            Instant failedAt) {
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        OffsetDateTime failedAtUtc = failedAt.atOffset(ZoneOffset.UTC);
        dsl.insertInto(LINK_CRAWL_FAILED_JOBS)
                .set(LINK_CRAWL_FAILED_JOBS.ID, UuidCreator.getTimeOrderedEpoch())
                .set(LINK_CRAWL_FAILED_JOBS.BATCH_ID, batchId)
                .set(LINK_CRAWL_FAILED_JOBS.LAST_RUN_ID, lastRunId)
                .set(LINK_CRAWL_FAILED_JOBS.ARTICLE_URL, articleUrl)
                .set(LINK_CRAWL_FAILED_JOBS.ERROR_STATUS_CODE, errorStatusCode)
                .set(LINK_CRAWL_FAILED_JOBS.ERROR_MESSAGE, errorMessage)
                .set(LINK_CRAWL_FAILED_JOBS.FAILURE_COUNT, 1)
                .set(LINK_CRAWL_FAILED_JOBS.LAST_FAILED_AT_UTC, failedAtUtc)
                .set(LINK_CRAWL_FAILED_JOBS.CREATED_AT_UTC, now)
                .set(LINK_CRAWL_FAILED_JOBS.UPDATED_AT_UTC, now)
                .onConflict(LINK_CRAWL_FAILED_JOBS.BATCH_ID, LINK_CRAWL_FAILED_JOBS.ARTICLE_URL)
                .doUpdate()
                // 해소됐던 URL이 다시 깨진 것은 이전 실패와 별개 사건이라 재시도 상한을 처음부터 다시 준다.
                .set(
                        LINK_CRAWL_FAILED_JOBS.FAILURE_COUNT,
                        DSL.when(
                                        LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull(),
                                        LINK_CRAWL_FAILED_JOBS.FAILURE_COUNT.plus(1))
                                .otherwise(1))
                .set(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC, DSL.castNull(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC))
                .set(LINK_CRAWL_FAILED_JOBS.LAST_RUN_ID, lastRunId)
                .set(LINK_CRAWL_FAILED_JOBS.ERROR_STATUS_CODE, errorStatusCode)
                .set(LINK_CRAWL_FAILED_JOBS.ERROR_MESSAGE, errorMessage)
                .set(LINK_CRAWL_FAILED_JOBS.LAST_FAILED_AT_UTC, failedAtUtc)
                .set(LINK_CRAWL_FAILED_JOBS.UPDATED_AT_UTC, now)
                .execute();
    }

    /**
     * 미해소일 때만 해소 시각을 쓰고, 이번 호출이 해소했는지를 돌려준다.
     * 조건을 UPDATE에 두어 같은 행을 동시에 해소하려는 요청 중 하나만 true를 받고, 이미 해소된 행을 다시 덮어쓰지 않는다.
     */
    @Override
    public boolean markResolvedIfUnresolved(UUID batchId, String articleUrl, Instant resolvedAt) {
        OffsetDateTime resolvedAtUtc = resolvedAt.atOffset(ZoneOffset.UTC);
        int updatedRowCount = dsl.update(LINK_CRAWL_FAILED_JOBS)
                .set(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC, resolvedAtUtc)
                .set(LINK_CRAWL_FAILED_JOBS.UPDATED_AT_UTC, resolvedAtUtc)
                .where(LINK_CRAWL_FAILED_JOBS
                        .BATCH_ID
                        .eq(batchId)
                        .and(LINK_CRAWL_FAILED_JOBS.ARTICLE_URL.eq(articleUrl))
                        .and(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull()))
                .execute();
        return updatedRowCount > 0;
    }

    /**
     * 재시도는 외부 fetch 동안 트랜잭션 밖에 있으므로, 그 사이 다른 경로가 해소한 행에 실패를 덮어쓰지 않도록 미해소일 때만 반영한다.
     */
    @Override
    public void recordRetryFailureIfUnresolved(
            UUID failedJobId, int errorStatusCode, String errorMessage, Instant failedAt) {
        OffsetDateTime failedAtUtc = failedAt.atOffset(ZoneOffset.UTC);
        dsl.update(LINK_CRAWL_FAILED_JOBS)
                .set(LINK_CRAWL_FAILED_JOBS.FAILURE_COUNT, LINK_CRAWL_FAILED_JOBS.FAILURE_COUNT.plus(1))
                .set(LINK_CRAWL_FAILED_JOBS.ERROR_STATUS_CODE, errorStatusCode)
                .set(LINK_CRAWL_FAILED_JOBS.ERROR_MESSAGE, errorMessage)
                .set(LINK_CRAWL_FAILED_JOBS.LAST_FAILED_AT_UTC, failedAtUtc)
                .set(LINK_CRAWL_FAILED_JOBS.UPDATED_AT_UTC, failedAtUtc)
                .where(LINK_CRAWL_FAILED_JOBS.ID.eq(failedJobId).and(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull()))
                .execute();
    }

    private Condition resolvedCondition(Boolean resolved) {
        if (resolved == null) {
            return DSL.noCondition();
        } else if (resolved) {
            return LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNotNull();
        } else {
            return LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull();
        }
    }

    private Map<UUID, LinkCrawlRun> findRunsById(Set<UUID> runIds) {
        Map<UUID, LinkCrawlRun> runsById = new LinkedHashMap<>();
        for (LinkCrawlRun run : linkCrawlRunRepository.findAllByIdIn(runIds)) {
            runsById.put(requireNotNull(run.getId()), run);
        }
        return runsById;
    }

    private List<LinkCrawlFailedJob> unresolvedJobs(UUID runId) {
        return unresolvedJobs(runId, null);
    }

    private List<LinkCrawlFailedJob> unresolvedJobs(UUID runId, Pageable pageable) {
        LinkCrawlRun run = linkCrawlRunRepository.findById(runId).orElseThrow();
        var query = dsl.selectFrom(LINK_CRAWL_FAILED_JOBS)
                .where(LINK_CRAWL_FAILED_JOBS
                        .LAST_RUN_ID
                        .eq(runId)
                        .and(LINK_CRAWL_FAILED_JOBS.RESOLVED_AT_UTC.isNull()))
                .orderBy(LINK_CRAWL_FAILED_JOBS.CREATED_AT_UTC.asc());

        Result<LinkCrawlFailedJobsRecord> records = pageable != null
                ? query.limit(pageable.getPageSize())
                        .offset(pageable.getOffset())
                        .fetch()
                : query.fetch();
        return records.map(record -> toLinkCrawlFailedJob(record, run.getBatch(), run));
    }

    private LinkCrawlFailedJob toLinkCrawlFailedJob(LinkCrawlFailedJobsRecord record) {
        LinkCrawlBatch batch = linkCrawlBatchRepository
                .findById(requireNotNull(record.getBatchId()))
                .orElseThrow();
        UUID lastRunId = record.getLastRunId();
        LinkCrawlRun lastRun = lastRunId == null
                ? null
                : linkCrawlRunRepository.findById(lastRunId).orElse(null);
        return toLinkCrawlFailedJob(record, batch, lastRun);
    }

    private LinkCrawlFailedJob toLinkCrawlFailedJob(
            LinkCrawlFailedJobsRecord record, LinkCrawlBatch batch, LinkCrawlRun lastRun) {
        OffsetDateTime resolvedAtUtc = record.getResolvedAtUtc();
        LinkCrawlFailedJob failedJob = LinkCrawlFailedJob.builder()
                .batch(batch)
                .articleUrl(requireNotNull(record.getArticleUrl()))
                .errorStatusCode(requireNotNull(record.getErrorStatusCode()))
                .errorMessage(requireNotNull(record.getErrorMessage()))
                .failureCount(requireNotNull(record.getFailureCount()))
                .resolvedAt(resolvedAtUtc == null ? null : resolvedAtUtc.toInstant())
                .lastFailedAt(requireNotNull(record.getLastFailedAtUtc()).toInstant())
                .lastRun(lastRun)
                .build();
        failedJob.setId(requireNotNull(record.getId()));
        failedJob.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        failedJob.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return failedJob;
    }
}
