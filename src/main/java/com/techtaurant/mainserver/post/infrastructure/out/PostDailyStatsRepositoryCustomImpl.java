package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.PostDailyStats.POST_DAILY_STATS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.PostDailyStatsRecord;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostDailyStats;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.TableField;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PostDailyStatsRepositoryCustomImpl implements PostDailyStatsRepository {
    private final DSLContext dsl;

    @Override
    public PostDailyStats save(PostDailyStats stats) {
        UUID id = stats.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            stats.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(POST_DAILY_STATS)
                .set(POST_DAILY_STATS.ID, id)
                .set(POST_DAILY_STATS.POST_ID, requireNotNull(stats.getPost().getId()))
                .set(POST_DAILY_STATS.STAT_DATE, stats.getStatDate())
                .set(POST_DAILY_STATS.VIEW_COUNT, stats.getViewCount())
                .set(POST_DAILY_STATS.LIKE_COUNT, stats.getLikeCount())
                .set(POST_DAILY_STATS.COMMENT_COUNT, stats.getCommentCount())
                .set(POST_DAILY_STATS.CREATED_AT_UTC, stats.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(POST_DAILY_STATS.UPDATED_AT_UTC, now)
                .onConflict(POST_DAILY_STATS.ID)
                .doUpdate()
                .set(POST_DAILY_STATS.VIEW_COUNT, stats.getViewCount())
                .set(POST_DAILY_STATS.LIKE_COUNT, stats.getLikeCount())
                .set(POST_DAILY_STATS.COMMENT_COUNT, stats.getCommentCount())
                .set(POST_DAILY_STATS.UPDATED_AT_UTC, now)
                .execute();
        stats.setUpdatedAt(now.toInstant());
        return stats;
    }

    @Override
    public List<PostDailyStats> saveAll(Iterable<PostDailyStats> stats) {
        List<PostDailyStats> savedStats = new ArrayList<>();
        for (PostDailyStats dailyStats : stats) {
            savedStats.add(save(dailyStats));
        }
        return savedStats;
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(POST_DAILY_STATS).execute();
    }

    @Override
    public List<PostDailyStats> findAll() {
        return dsl.selectFrom(POST_DAILY_STATS).fetch().map(this::toPostDailyStats);
    }

    @Override
    public int insertIfAbsent(UUID id, UUID postId, LocalDate statDate) {
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);

        // 충돌 타깃은 실제 제약인 UNIQUE(post_id, stat_date)여야 한다.
        // PK(id)를 타깃으로 두면 매번 새 UUID라 충돌이 잡히지 않고 23505가 트랜잭션을 중단시킨다.
        return dsl.insertInto(POST_DAILY_STATS)
                .set(POST_DAILY_STATS.ID, id)
                .set(POST_DAILY_STATS.POST_ID, postId)
                .set(POST_DAILY_STATS.STAT_DATE, statDate)
                .set(POST_DAILY_STATS.VIEW_COUNT, 0L)
                .set(POST_DAILY_STATS.LIKE_COUNT, 0L)
                .set(POST_DAILY_STATS.COMMENT_COUNT, 0L)
                .set(POST_DAILY_STATS.CREATED_AT_UTC, now)
                .set(POST_DAILY_STATS.UPDATED_AT_UTC, now)
                .onConflict(POST_DAILY_STATS.POST_ID, POST_DAILY_STATS.STAT_DATE)
                .doNothing()
                .execute();
    }

    @Override
    public int incrementViewCount(UUID postId, LocalDate statDate) {
        return increment(postId, statDate, POST_DAILY_STATS.VIEW_COUNT, 1L);
    }

    @Override
    public int incrementLikeCount(UUID postId, LocalDate statDate) {
        return increment(postId, statDate, POST_DAILY_STATS.LIKE_COUNT, 1L);
    }

    @Override
    public int decrementLikeCount(UUID postId, LocalDate statDate) {
        return increment(postId, statDate, POST_DAILY_STATS.LIKE_COUNT, -1L);
    }

    @Override
    public int incrementCommentCount(UUID postId, LocalDate statDate) {
        return increment(postId, statDate, POST_DAILY_STATS.COMMENT_COUNT, 1L);
    }

    @Override
    public int decrementCommentCount(UUID postId, LocalDate statDate) {
        return increment(postId, statDate, POST_DAILY_STATS.COMMENT_COUNT, -1L);
    }

    private int increment(UUID postId, LocalDate statDate, TableField<?, Long> field, long amount) {
        return dsl.update(POST_DAILY_STATS)
                .set(field, field.plus(amount))
                .set(POST_DAILY_STATS.UPDATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .where(POST_DAILY_STATS.POST_ID.eq(postId).and(POST_DAILY_STATS.STAT_DATE.eq(statDate)))
                .execute();
    }

    private PostDailyStats toPostDailyStats(PostDailyStatsRecord record) {
        Post post = Post.builder()
                .title("")
                .content("")
                .author(User.builder()
                        .name("")
                        .email("")
                        .provider(OAuthProvider.GOOGLE)
                        .identifier("")
                        .role(UserRole.USER)
                        .profileImageUrl("")
                        .build())
                .build();
        post.setId(requireNotNull(record.getPostId()));
        PostDailyStats postDailyStats = PostDailyStats.builder()
                .post(post)
                .statDate(requireNotNull(record.getStatDate()))
                .viewCount(requireNotNull(record.getViewCount()))
                .likeCount(requireNotNull(record.getLikeCount()))
                .commentCount(requireNotNull(record.getCommentCount()))
                .build();
        postDailyStats.setId(requireNotNull(record.getId()));
        postDailyStats.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        postDailyStats.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return postDailyStats;
    }
}
