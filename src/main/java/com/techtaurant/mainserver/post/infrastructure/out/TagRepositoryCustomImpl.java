package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.PostTags.POST_TAGS;
import static com.techtaurant.mainserver.jooq.tables.Tags.TAGS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.TagsRecord;
import com.techtaurant.mainserver.post.entity.Tag;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TagRepositoryCustomImpl implements TagRepository {
    private final DSLContext dsl;

    @Override
    public Tag save(Tag tag) {
        UUID id = tag.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            tag.setId(id);
        }
        Instant now = Instant.now();
        dsl.insertInto(TAGS)
                .set(TAGS.ID, id)
                .set(TAGS.NAME, tag.getName())
                .set(TAGS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .set(TAGS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .execute();
        tag.setCreatedAt(now);
        tag.setUpdatedAt(now);
        return tag;
    }

    @Override
    public Tag saveAndFlush(Tag tag) {
        return save(tag);
    }

    @Override
    public Optional<Tag> findById(UUID id) {
        TagsRecord record = dsl.selectFrom(TAGS).where(TAGS.ID.eq(id)).fetchOne();
        return Optional.ofNullable(record == null ? null : toTag(record));
    }

    @Override
    public Tag findByName(String name) {
        TagsRecord record = dsl.selectFrom(TAGS).where(TAGS.NAME.eq(name)).fetchOne();
        return record == null ? null : toTag(record);
    }

    @Override
    public List<Tag> findByNameIn(Collection<String> names) {
        if (names.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl.selectFrom(TAGS).where(TAGS.NAME.in(names)).fetch().map(this::toTag);
        }
    }

    @Override
    public List<TagWithPostCountProjection> findAllWithPostCount(String name, int limit) {
        return fetchTagCounts(nameCondition(name), null, limit);
    }

    @Override
    public List<TagWithPostCountProjection> findAllWithPostCountAfterCursor(
            String name, long lastPostCount, UUID lastTagId, int limit) {
        Field<Long> postCount = postCountField();
        Condition cursorCondition =
                postCount.lt(lastPostCount).or(postCount.eq(lastPostCount).and(TAGS.ID.gt(lastTagId)));
        return fetchTagCounts(nameCondition(name), cursorCondition, limit);
    }

    private List<TagWithPostCountProjection> fetchTagCounts(Condition condition, Condition cursorCondition, int limit) {
        Field<Long> postCount = postCountField();
        return dsl.select(TAGS.ID, TAGS.NAME, TAGS.CREATED_AT_UTC, TAGS.UPDATED_AT_UTC, postCount)
                .from(TAGS)
                .join(POST_TAGS)
                .on(TAGS.ID.eq(POST_TAGS.TAG_ID))
                .where(condition)
                .groupBy(TAGS.ID, TAGS.NAME, TAGS.CREATED_AT_UTC, TAGS.UPDATED_AT_UTC)
                .having(cursorCondition != null ? cursorCondition : DSL.trueCondition())
                .orderBy(postCount.desc(), TAGS.ID.asc())
                .limit(limit)
                .fetch(record -> TagPostCount.builder()
                        .id(requireNotNull(record.get(TAGS.ID)))
                        .name(requireNotNull(record.get(TAGS.NAME)))
                        .createdAt(
                                requireNotNull(record.get(TAGS.CREATED_AT_UTC)).toInstant())
                        .updatedAt(
                                requireNotNull(record.get(TAGS.UPDATED_AT_UTC)).toInstant())
                        .postCount(requireNotNull(record.get(postCount)))
                        .build());
    }

    private Condition nameCondition(String name) {
        if (name != null) {
            return TAGS.NAME.likeIgnoreCase("%" + name + "%");
        }
        return DSL.trueCondition();
    }

    private Field<Long> postCountField() {
        return DSL.coalesce(DSL.count(POST_TAGS.POST_ID).cast(Long.class), 0L);
    }

    private Tag toTag(TagsRecord record) {
        Tag tag = Tag.builder().name(requireNotNull(record.getName())).build();
        tag.setId(requireNotNull(record.getId()));
        tag.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        tag.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return tag;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class TagPostCount implements TagWithPostCountProjection {
        @NonNull
        UUID id;

        @NonNull
        String name;

        @NonNull
        Instant createdAt;

        @NonNull
        Instant updatedAt;

        long postCount;

        @Override
        public UUID getId() {
            return id;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Instant getCreatedAt() {
            return createdAt;
        }

        @Override
        public Instant getUpdatedAt() {
            return updatedAt;
        }

        @Override
        public long getPostCount() {
            return postCount;
        }
    }
}
