package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkCrawlBatches.LINK_CRAWL_BATCHES;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkCrawlBatchesRecord;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkCrawlBatchRepositoryCustomImpl implements LinkCrawlBatchRepository {
    private final DSLContext dsl;

    @Override
    public LinkCrawlBatch save(LinkCrawlBatch batch) {
        UUID id = batch.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            batch.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        Instant lastTriggeredAt = batch.getLastTriggeredAt();
        OffsetDateTime lastTriggeredAtUtc = lastTriggeredAt == null ? null : lastTriggeredAt.atOffset(ZoneOffset.UTC);
        dsl.insertInto(LINK_CRAWL_BATCHES)
                .set(LINK_CRAWL_BATCHES.ID, id)
                .set(
                        LINK_CRAWL_BATCHES.COMPANY_USER_ID,
                        requireNotNull(batch.getCompanyUser().getId()))
                .set(LINK_CRAWL_BATCHES.NAME, batch.getName())
                .set(LINK_CRAWL_BATCHES.BASE_URL, batch.getBaseUrl())
                .set(LINK_CRAWL_BATCHES.PAGE_URI_TEMPLATE, batch.getPageUriTemplate())
                .set(LINK_CRAWL_BATCHES.ITEM_SELECTOR, batch.getItemSelector())
                .set(LINK_CRAWL_BATCHES.ARTICLE_LINK_SELECTOR, batch.getArticleLinkSelector())
                .set(LINK_CRAWL_BATCHES.TITLE_SELECTOR, batch.getTitleSelector())
                .set(LINK_CRAWL_BATCHES.SUMMARY_SELECTOR, batch.getSummarySelector())
                .set(LINK_CRAWL_BATCHES.PUBLISHED_AT_SELECTORS, batch.getCreatedAtSelectors())
                .set(LINK_CRAWL_BATCHES.TAG_NAMES, batch.getTagNames())
                .set(LINK_CRAWL_BATCHES.CRON_EXPRESSION, batch.getCronExpression())
                .set(LINK_CRAWL_BATCHES.START_PAGE, batch.getStartPage())
                .set(LINK_CRAWL_BATCHES.END_PAGE, batch.getEndPage())
                .set(LINK_CRAWL_BATCHES.ACTIVE, batch.getActive())
                .set(LINK_CRAWL_BATCHES.LAST_TRIGGERED_AT_UTC, lastTriggeredAtUtc)
                .set(LINK_CRAWL_BATCHES.CREATED_AT_UTC, batch.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_CRAWL_BATCHES.UPDATED_AT_UTC, now)
                .onConflict(LINK_CRAWL_BATCHES.ID)
                .doUpdate()
                .set(LINK_CRAWL_BATCHES.NAME, batch.getName())
                .set(LINK_CRAWL_BATCHES.BASE_URL, batch.getBaseUrl())
                .set(LINK_CRAWL_BATCHES.PAGE_URI_TEMPLATE, batch.getPageUriTemplate())
                .set(LINK_CRAWL_BATCHES.ITEM_SELECTOR, batch.getItemSelector())
                .set(LINK_CRAWL_BATCHES.ARTICLE_LINK_SELECTOR, batch.getArticleLinkSelector())
                .set(LINK_CRAWL_BATCHES.TITLE_SELECTOR, batch.getTitleSelector())
                .set(LINK_CRAWL_BATCHES.SUMMARY_SELECTOR, batch.getSummarySelector())
                .set(LINK_CRAWL_BATCHES.PUBLISHED_AT_SELECTORS, batch.getCreatedAtSelectors())
                .set(LINK_CRAWL_BATCHES.TAG_NAMES, batch.getTagNames())
                .set(LINK_CRAWL_BATCHES.CRON_EXPRESSION, batch.getCronExpression())
                .set(LINK_CRAWL_BATCHES.START_PAGE, batch.getStartPage())
                .set(LINK_CRAWL_BATCHES.END_PAGE, batch.getEndPage())
                .set(LINK_CRAWL_BATCHES.ACTIVE, batch.getActive())
                .set(LINK_CRAWL_BATCHES.LAST_TRIGGERED_AT_UTC, lastTriggeredAtUtc)
                .set(LINK_CRAWL_BATCHES.UPDATED_AT_UTC, now)
                .execute();
        batch.setUpdatedAt(now.toInstant());
        return batch;
    }

    @Override
    public LinkCrawlBatch saveAndFlush(LinkCrawlBatch batch) {
        return save(batch);
    }

    @Override
    public List<LinkCrawlBatch> findAll() {
        return dsl.selectFrom(LINK_CRAWL_BATCHES).fetch().map(this::toLinkCrawlBatch);
    }

    @Override
    public Optional<LinkCrawlBatch> findById(UUID id) {
        LinkCrawlBatchesRecord record = dsl.selectFrom(LINK_CRAWL_BATCHES)
                .where(LINK_CRAWL_BATCHES.ID.eq(id))
                .fetchOne();
        return Optional.ofNullable(record == null ? null : toLinkCrawlBatch(record));
    }

    @Override
    public boolean existsById(UUID id) {
        return dsl.fetchExists(LINK_CRAWL_BATCHES, LINK_CRAWL_BATCHES.ID.eq(id));
    }

    @Override
    public List<LinkCrawlBatch> findAllByCompanyUserId(UUID companyUserId) {
        return dsl.selectFrom(LINK_CRAWL_BATCHES)
                .where(LINK_CRAWL_BATCHES.COMPANY_USER_ID.eq(companyUserId))
                .fetch()
                .map(this::toLinkCrawlBatch);
    }

    @Override
    public List<LinkCrawlBatch> findAllByActiveTrue() {
        return dsl.selectFrom(LINK_CRAWL_BATCHES)
                .where(LINK_CRAWL_BATCHES.ACTIVE.isTrue())
                .fetch()
                .map(this::toLinkCrawlBatch);
    }

    private LinkCrawlBatch toLinkCrawlBatch(LinkCrawlBatchesRecord record) {
        OffsetDateTime lastTriggeredAtUtc = record.getLastTriggeredAtUtc();
        LinkCrawlBatch batch = LinkCrawlBatch.builder()
                .companyUser(userReference(requireNotNull(record.getCompanyUserId())))
                .name(requireNotNull(record.getName()))
                .baseUrl(requireNotNull(record.getBaseUrl()))
                .pageUriTemplate(requireNotNull(record.getPageUriTemplate()))
                .itemSelector(requireNotNull(record.getItemSelector()))
                .articleLinkSelector(requireNotNull(record.getArticleLinkSelector()))
                .titleSelector(requireNotNull(record.getTitleSelector()))
                .summarySelector(record.getSummarySelector())
                .createdAtSelectors(record.getPublishedAtSelectors())
                .tagNames(record.getTagNames())
                .cronExpression(requireNotNull(record.getCronExpression()))
                .startPage(requireNotNull(record.getStartPage()))
                .endPage(requireNotNull(record.getEndPage()))
                .active(requireNotNull(record.getActive()))
                .lastTriggeredAt(lastTriggeredAtUtc == null ? null : lastTriggeredAtUtc.toInstant())
                .build();
        batch.setId(requireNotNull(record.getId()));
        batch.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        batch.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return batch;
    }

    private User userReference(UUID userId) {
        User user = User.builder()
                .name("")
                .email("")
                .provider(OAuthProvider.GOOGLE)
                .identifier("")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        user.setId(userId);
        return user;
    }
}
