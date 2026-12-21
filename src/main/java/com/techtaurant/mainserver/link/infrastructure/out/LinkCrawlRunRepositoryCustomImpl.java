package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.jooq.PostgresEnumValue.postgresEnumValue;
import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkCrawlRuns.LINK_CRAWL_RUNS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkCrawlRunsRecord;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus;
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkCrawlRunRepositoryCustomImpl implements LinkCrawlRunRepository {
    private final DSLContext dsl;
    private final LinkCrawlBatchRepository linkCrawlBatchRepository;

    @Override
    public LinkCrawlRun save(LinkCrawlRun run) {
        UUID id = run.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            run.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(LINK_CRAWL_RUNS)
                .set(LINK_CRAWL_RUNS.ID, id)
                .set(LINK_CRAWL_RUNS.BATCH_ID, requireNotNull(run.getBatch().getId()))
                .set(
                        LINK_CRAWL_RUNS.TRIGGER_TYPE,
                        postgresEnumValue("link_crawl_run_trigger_type", run.getTriggerType()))
                .set(LINK_CRAWL_RUNS.STATUS, postgresEnumValue("link_crawl_run_status", run.getStatus()))
                .set(LINK_CRAWL_RUNS.COLLECTED_COUNT, run.getCollectedCount())
                .set(LINK_CRAWL_RUNS.NEW_LINK_COUNT, run.getNewLinkCount())
                .set(LINK_CRAWL_RUNS.EXISTING_LINK_COUNT, run.getExistingLinkCount())
                .set(LINK_CRAWL_RUNS.SKIPPED_COUNT, run.getSkippedCount())
                .set(LINK_CRAWL_RUNS.FAILED_JOB_COUNT, run.getFailedJobCount())
                .set(LINK_CRAWL_RUNS.ERROR_STATUS_CODE, run.getErrorStatusCode())
                .set(LINK_CRAWL_RUNS.ERROR_MESSAGE, run.getErrorMessage())
                .set(LINK_CRAWL_RUNS.STARTED_AT_UTC, run.getStartedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_CRAWL_RUNS.FINISHED_AT_UTC, run.getFinishedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_CRAWL_RUNS.CREATED_AT_UTC, run.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_CRAWL_RUNS.UPDATED_AT_UTC, now)
                .onConflict(LINK_CRAWL_RUNS.ID)
                .doUpdate()
                .set(LINK_CRAWL_RUNS.STATUS, postgresEnumValue("link_crawl_run_status", run.getStatus()))
                .set(LINK_CRAWL_RUNS.COLLECTED_COUNT, run.getCollectedCount())
                .set(LINK_CRAWL_RUNS.NEW_LINK_COUNT, run.getNewLinkCount())
                .set(LINK_CRAWL_RUNS.EXISTING_LINK_COUNT, run.getExistingLinkCount())
                .set(LINK_CRAWL_RUNS.SKIPPED_COUNT, run.getSkippedCount())
                .set(LINK_CRAWL_RUNS.FAILED_JOB_COUNT, run.getFailedJobCount())
                .set(LINK_CRAWL_RUNS.ERROR_STATUS_CODE, run.getErrorStatusCode())
                .set(LINK_CRAWL_RUNS.ERROR_MESSAGE, run.getErrorMessage())
                .set(LINK_CRAWL_RUNS.FINISHED_AT_UTC, run.getFinishedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_CRAWL_RUNS.UPDATED_AT_UTC, now)
                .execute();
        run.setUpdatedAt(now.toInstant());
        linkCrawlBatchRepository.save(run.getBatch());
        return run;
    }

    @Override
    public Optional<LinkCrawlRun> findById(UUID id) {
        LinkCrawlRunsRecord record =
                dsl.selectFrom(LINK_CRAWL_RUNS).where(LINK_CRAWL_RUNS.ID.eq(id)).fetchOne();
        LinkCrawlRun run = record == null
                ? null
                : toLinkCrawlRun(
                        record,
                        linkCrawlBatchRepository
                                .findById(requireNotNull(record.getBatchId()))
                                .orElseThrow());
        return Optional.ofNullable(run);
    }

    @Override
    public boolean existsById(UUID id) {
        return dsl.fetchExists(LINK_CRAWL_RUNS, LINK_CRAWL_RUNS.ID.eq(id));
    }

    @Override
    public List<LinkCrawlRun> findAllByBatchIdOrderByStartedAtDesc(UUID batchId) {
        return dsl.selectFrom(LINK_CRAWL_RUNS)
                .where(LINK_CRAWL_RUNS.BATCH_ID.eq(batchId))
                .orderBy(LINK_CRAWL_RUNS.STARTED_AT_UTC.desc())
                .fetch()
                .map(record -> toLinkCrawlRun(record));
    }

    @Override
    public List<LinkCrawlRun> findAllByIdIn(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl.selectFrom(LINK_CRAWL_RUNS)
                    .where(LINK_CRAWL_RUNS.ID.in(ids))
                    .fetch()
                    .map(record -> toLinkCrawlRun(record));
        }
    }

    /**
     * 다른 실행의 status만 바꾸므로 전체 행 저장(save)을 쓰지 않는다. save는 실행이 들고 있는 배치까지 함께 저장한다.
     */
    @Override
    public void markCarriedOver(UUID runId) {
        dsl.update(LINK_CRAWL_RUNS)
                .set(
                        LINK_CRAWL_RUNS.STATUS,
                        postgresEnumValue("link_crawl_run_status", LinkCrawlRunStatus.CARRIED_OVER))
                .set(LINK_CRAWL_RUNS.UPDATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .where(LINK_CRAWL_RUNS.ID.eq(runId))
                .execute();
    }

    private LinkCrawlRun toLinkCrawlRun(LinkCrawlRunsRecord record) {
        return toLinkCrawlRun(record, batchReference(requireNotNull(record.getBatchId())));
    }

    private LinkCrawlRun toLinkCrawlRun(LinkCrawlRunsRecord record, LinkCrawlBatch batch) {
        LinkCrawlRun run = LinkCrawlRun.builder()
                .batch(batch)
                .triggerType(LinkCrawlRunTriggerType.valueOf(requireNotNull(record.getTriggerType())))
                .status(LinkCrawlRunStatus.valueOf(requireNotNull(record.getStatus())))
                .collectedCount(requireNotNull(record.getCollectedCount()))
                .newLinkCount(requireNotNull(record.getNewLinkCount()))
                .existingLinkCount(requireNotNull(record.getExistingLinkCount()))
                .skippedCount(requireNotNull(record.getSkippedCount()))
                .failedJobCount(requireNotNull(record.getFailedJobCount()))
                .errorStatusCode(record.getErrorStatusCode())
                .errorMessage(record.getErrorMessage())
                .startedAt(requireNotNull(record.getStartedAtUtc()).toInstant())
                .finishedAt(requireNotNull(record.getFinishedAtUtc()).toInstant())
                .build();
        run.setId(requireNotNull(record.getId()));
        run.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        run.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return run;
    }

    private LinkCrawlBatch batchReference(UUID batchId) {
        LinkCrawlBatch batch = LinkCrawlBatch.builder()
                .companyUser(User.builder()
                        .name("")
                        .email("")
                        .provider(OAuthProvider.GOOGLE)
                        .identifier("")
                        .role(UserRole.USER)
                        .profileImageUrl("")
                        .build())
                .name("")
                .baseUrl("")
                .pageUriTemplate("")
                .itemSelector("")
                .articleLinkSelector("")
                .titleSelector("")
                .cronExpression("")
                .build();
        batch.setId(batchId);
        return batch;
    }
}
