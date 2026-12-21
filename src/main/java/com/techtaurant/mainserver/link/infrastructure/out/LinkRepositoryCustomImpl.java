package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkDailyStats.LINK_DAILY_STATS;
import static com.techtaurant.mainserver.jooq.tables.LinkTags.LINK_TAGS;
import static com.techtaurant.mainserver.jooq.tables.Links.LINKS;
import static com.techtaurant.mainserver.jooq.tables.Tags.TAGS;
import static com.techtaurant.mainserver.jooq.tables.UserLinks.USER_LINKS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinksRecord;
import com.techtaurant.mainserver.jooq.tables.records.TagsRecord;
import com.techtaurant.mainserver.link.dto.LinkCursor;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.enums.LinkPeriod;
import com.techtaurant.mainserver.link.enums.LinkSortType;
import com.techtaurant.mainserver.post.entity.Tag;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Result;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** 공개 링크의 키셋 페이지를 jOOQ DSL로 조회한다. */
@Repository
@RequiredArgsConstructor
public class LinkRepositoryCustomImpl implements LinkRepository {
    private final DSLContext dsl;

    @Override
    public Link save(Link link) {
        UUID id = link.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            link.setId(id);
        }
        Instant now = Instant.now();
        if (dsl.fetchExists(LINKS, LINKS.ID.eq(id))) {
            // 조회수/좋아요는 increment/decrement SQL이 원자적으로 소유하므로,
            // 크롤 갱신이 조회 시점 값을 그대로 덮어써 동시 증감을 유실시키지 않도록 UPDATE 대상에서 제외한다.
            dsl.update(LINKS)
                    .set(LINKS.TITLE, link.getTitle())
                    .set(LINKS.URL, link.getUrl())
                    .set(LINKS.SUMMARY, link.getSummary())
                    .set(LINKS.CREATED_AT_UTC, link.getCreatedAt().atOffset(ZoneOffset.UTC))
                    .set(LINKS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .where(LINKS.ID.eq(id))
                    .execute();
            Set<UUID> tagIds = link.getTags().stream()
                    .map(tag -> requireNotNull(tag.getId()))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            syncLinkTags(id, tagIds);
        } else {
            dsl.insertInto(LINKS)
                    .set(LINKS.ID, id)
                    .set(LINKS.TITLE, link.getTitle())
                    .set(LINKS.URL, link.getUrl())
                    .set(LINKS.SUMMARY, link.getSummary())
                    .set(LINKS.VIEW_COUNT, link.getViewCount())
                    .set(LINKS.LIKE_COUNT, link.getLikeCount())
                    .set(LINKS.CREATED_AT_UTC, link.getCreatedAt().atOffset(ZoneOffset.UTC))
                    .set(LINKS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .execute();
            List<UUID> tagIds = link.getTags().stream()
                    .map(tag -> requireNotNull(tag.getId()))
                    .toList();
            insertLinkTags(id, tagIds);
        }
        link.setUpdatedAt(now);
        return link;
    }

    /**
     * 저장하려는 태그 집합과 현재 link_tags 행을 비교해 실제 변경분만 반영한다.
     * 크롤 갱신은 태그를 바꾸지 않으므로, 전체 삭제/재삽입을 두면 실행마다 기존 링크의 태그 행이
     * 그대로 재작성되고 같은 링크를 동시에 갱신하는 배치끼리 잠금 경합이 생긴다.
     */
    private void syncLinkTags(UUID linkId, Set<UUID> tagIds) {
        Set<UUID> currentTagIds = dsl
                .select(LINK_TAGS.TAG_ID)
                .from(LINK_TAGS)
                .where(LINK_TAGS.LINK_ID.eq(linkId))
                .fetch(LINK_TAGS.TAG_ID)
                .stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<UUID> removedTagIds = new LinkedHashSet<>(currentTagIds);
        removedTagIds.removeAll(tagIds);
        Set<UUID> addedTagIds = new LinkedHashSet<>(tagIds);
        addedTagIds.removeAll(currentTagIds);

        if (!removedTagIds.isEmpty()) {
            dsl.deleteFrom(LINK_TAGS)
                    .where(LINK_TAGS.LINK_ID.eq(linkId).and(LINK_TAGS.TAG_ID.in(removedTagIds)))
                    .execute();
        }
        insertLinkTags(linkId, addedTagIds);
    }

    private void insertLinkTags(UUID linkId, Collection<UUID> tagIds) {
        for (UUID tagId : tagIds) {
            dsl.insertInto(LINK_TAGS)
                    .set(LINK_TAGS.LINK_ID, linkId)
                    .set(LINK_TAGS.TAG_ID, tagId)
                    .execute();
        }
    }

    @Override
    public Link saveAndFlush(Link link) {
        return save(link);
    }

    @Override
    public void delete(Link link) {
        UUID id = link.getId();
        if (id != null) {
            dsl.deleteFrom(LINK_TAGS).where(LINK_TAGS.LINK_ID.eq(id)).execute();
            dsl.deleteFrom(LINKS).where(LINKS.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAll() {
        dsl.deleteFrom(LINKS).execute();
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(LINKS).execute();
    }

    @Override
    public List<Link> findAll() {
        return fetchLinks(DSL.trueCondition());
    }

    @Override
    public void incrementViewCount(UUID linkId) {
        dsl.update(LINKS)
                .set(LINKS.VIEW_COUNT, LINKS.VIEW_COUNT.plus(1L))
                .where(LINKS.ID.eq(linkId))
                .execute();
    }

    @Override
    public void incrementLikeCount(UUID linkId) {
        dsl.update(LINKS)
                .set(LINKS.LIKE_COUNT, LINKS.LIKE_COUNT.plus(1L))
                .where(LINKS.ID.eq(linkId))
                .execute();
    }

    @Override
    public void decrementLikeCount(UUID linkId) {
        dsl.update(LINKS)
                .set(LINKS.LIKE_COUNT, LINKS.LIKE_COUNT.minus(1L))
                .where(LINKS.ID.eq(linkId))
                .execute();
    }

    @Override
    public Optional<Link> findById(UUID id) {
        return Optional.ofNullable(findByIdWithTags(id));
    }

    @Override
    public boolean existsById(UUID id) {
        return dsl.fetchExists(LINKS, LINKS.ID.eq(id));
    }

    @Override
    public Link findByUrl(String url) {
        List<Link> links = fetchLinks(LINKS.URL.eq(url));
        return links.isEmpty() ? null : links.get(0);
    }

    @Override
    public Link findByIdWithTags(UUID linkId) {
        List<Link> links = fetchLinks(LINKS.ID.eq(linkId));
        return links.isEmpty() ? null : links.get(0);
    }

    @Override
    public List<Link> findAllWithTags() {
        return fetchLinks(DSL.trueCondition());
    }

    @Override
    public List<Link> findAllByConnectedUserIdWithTags(UUID companyUserId) {
        return fetchLinks(DSL.exists(dsl.selectOne()
                .from(USER_LINKS)
                .where(USER_LINKS.LINK_ID.eq(LINKS.ID).and(USER_LINKS.USER_ID.eq(companyUserId)))));
    }

    @Override
    public List<Link> findAllByIdInWithTags(List<UUID> linkIds) {
        if (linkIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return fetchLinks(LINKS.ID.in(linkIds));
        }
    }

    @Override
    public List<RankedLinkId> findPublicLinkIds(
            LinkCursor cursor,
            int limit,
            LinkSortType sortType,
            LinkPeriod period,
            UUID sourceCompanyUserId,
            String tag) {
        return switch (sortType) {
            case PUBLISHED -> findPublishedLinks(cursor, limit, period, sourceCompanyUserId, tag);
            case LIKE, SAVE -> findStatRankedLinks(cursor, limit, sortType, period, sourceCompanyUserId, tag);
        };
    }

    private List<RankedLinkId> findPublishedLinks(
            LinkCursor cursor, int limit, LinkPeriod period, UUID sourceCompanyUserId, String tag) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(baseCondition(sourceCompanyUserId, tag));
        Integer days = period.getDays();
        if (days != null) {
            conditions.add(LINKS.CREATED_AT_UTC.ge(
                    Instant.now().minus(days.longValue(), ChronoUnit.DAYS).atOffset(ZoneOffset.UTC)));
        }
        if (cursor != null) {
            conditions.add(createdAtCursorCondition(cursor));
        }

        return dsl.select(LINKS.ID)
                .from(LINKS)
                .where(conditions)
                .orderBy(LINKS.CREATED_AT_UTC.desc(), LINKS.ID.desc())
                .limit(limit)
                .fetch(record -> RankedLinkId.builder()
                        .linkId(requireNotNull(record.get(LINKS.ID)))
                        .sortValue(0L)
                        .build());
    }

    private List<RankedLinkId> findStatRankedLinks(
            LinkCursor cursor,
            int limit,
            LinkSortType sortType,
            LinkPeriod period,
            UUID sourceCompanyUserId,
            String tag) {
        Field<Long> sortValue = dailyStatSum(sortType);
        List<Condition> conditions = new ArrayList<>();
        conditions.add(baseCondition(sourceCompanyUserId, tag));
        Integer days = period.getDays();
        if (days != null) {
            conditions.add(LINK_DAILY_STATS.STAT_DATE.ge(statsCutoffDate(days)));
        }
        Condition cursorCondition = cursor == null ? null : statsCursorCondition(cursor, sortValue);

        return dsl.select(LINKS.ID, sortValue)
                .from(LINKS)
                .join(LINK_DAILY_STATS)
                .on(LINK_DAILY_STATS.LINK_ID.eq(LINKS.ID))
                .where(conditions)
                .groupBy(LINKS.ID, LINKS.CREATED_AT_UTC)
                .having(cursorCondition != null ? cursorCondition : DSL.trueCondition())
                .orderBy(sortValue.desc(), LINKS.CREATED_AT_UTC.desc(), LINKS.ID.desc())
                .limit(limit)
                .fetch(record -> RankedLinkId.builder()
                        .linkId(requireNotNull(record.get(LINKS.ID)))
                        .sortValue(requireNotNull(record.get(sortValue)))
                        .build());
    }

    private Condition baseCondition(UUID sourceCompanyUserId, String tag) {
        List<Condition> conditions = new ArrayList<>();
        if (sourceCompanyUserId != null) {
            conditions.add(DSL.exists(dsl.selectOne()
                    .from(USER_LINKS)
                    .where(USER_LINKS.LINK_ID.eq(LINKS.ID).and(USER_LINKS.USER_ID.eq(sourceCompanyUserId)))));
        }
        if (tag != null) {
            conditions.add(DSL.exists(dsl.selectOne()
                    .from(LINK_TAGS)
                    .join(TAGS)
                    .on(LINK_TAGS.TAG_ID.eq(TAGS.ID))
                    .where(LINK_TAGS.LINK_ID.eq(LINKS.ID).and(TAGS.NAME.eq(tag)))));
        }

        Condition combinedCondition = DSL.trueCondition();
        for (Condition condition : conditions) {
            combinedCondition = combinedCondition.and(condition);
        }
        return combinedCondition;
    }

    private Condition createdAtCursorCondition(LinkCursor cursor) {
        OffsetDateTime cursorInstant = cursor.getSortInstant().atOffset(ZoneOffset.UTC);
        return LINKS.CREATED_AT_UTC
                .lt(cursorInstant)
                .or(LINKS.CREATED_AT_UTC.eq(cursorInstant).and(LINKS.ID.lt(cursor.getId())));
    }

    private Condition statsCursorCondition(LinkCursor cursor, Field<Long> sortValue) {
        OffsetDateTime cursorInstant = cursor.getSortInstant().atOffset(ZoneOffset.UTC);
        Condition sameSortValue = sortValue.eq(cursor.getSortValue());

        return sortValue
                .lt(cursor.getSortValue())
                .or(sameSortValue.and(LINKS.CREATED_AT_UTC.lt(cursorInstant)))
                .or(sameSortValue.and(LINKS.CREATED_AT_UTC.eq(cursorInstant)).and(LINKS.ID.lt(cursor.getId())));
    }

    private Field<Long> dailyStatSum(LinkSortType sortType) {
        Field<Long> countField =
                switch (sortType) {
                    case LIKE -> LINK_DAILY_STATS.LIKE_COUNT;
                    case SAVE -> LINK_DAILY_STATS.SAVE_COUNT;
                    case PUBLISHED -> throw new IllegalStateException("PUBLISHED 정렬에는 일별 집계가 없습니다");
                };

        return DSL.coalesce(DSL.sum(countField).cast(Long.class), 0L);
    }

    private LocalDate statsCutoffDate(int days) {
        return LocalDate.now(ZoneOffset.UTC).minusDays(days);
    }

    private List<Link> fetchLinks(Condition condition) {
        Result<Record> rows = dsl.select(LINKS.asterisk(), TAGS.asterisk())
                .from(LINKS)
                .leftJoin(LINK_TAGS)
                .on(LINK_TAGS.LINK_ID.eq(LINKS.ID))
                .leftJoin(TAGS)
                .on(LINK_TAGS.TAG_ID.eq(TAGS.ID))
                .where(condition)
                .fetch();

        Map<UUID, List<Record>> rowsByLinkId = new LinkedHashMap<>();
        for (Record row : rows) {
            rowsByLinkId
                    .computeIfAbsent(requireNotNull(row.get(LINKS.ID)), linkId -> new ArrayList<>())
                    .add(row);
        }
        List<Link> links = new ArrayList<>();
        for (List<Record> linkRows : rowsByLinkId.values()) {
            links.add(toLink(linkRows));
        }
        return links;
    }

    private Link toLink(List<Record> rows) {
        LinksRecord linkRecord = rows.iterator().next().into(LINKS);
        Set<Tag> tags = new LinkedHashSet<>();
        for (Record row : rows) {
            TagsRecord tagRecord = row.into(TAGS);
            if (tagRecord.getId() != null) {
                tags.add(toTag(tagRecord));
            }
        }

        return toLink(linkRecord, tags);
    }

    private Link toLink(LinksRecord record, Set<Tag> tags) {
        Link link = Link.builder()
                .title(requireNotNull(record.getTitle()))
                .url(requireNotNull(record.getUrl()))
                .summary(requireNotNull(record.getSummary()))
                .tags(tags)
                .viewCount(requireNotNull(record.getViewCount()))
                .likeCount(requireNotNull(record.getLikeCount()))
                .createdAt(requireNotNull(record.getCreatedAtUtc()).toInstant())
                .build();
        link.setId(requireNotNull(record.getId()));
        link.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return link;
    }

    private Tag toTag(TagsRecord record) {
        Tag tag = Tag.builder().name(requireNotNull(record.getName())).build();
        tag.setId(requireNotNull(record.getId()));
        tag.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        tag.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return tag;
    }
}
