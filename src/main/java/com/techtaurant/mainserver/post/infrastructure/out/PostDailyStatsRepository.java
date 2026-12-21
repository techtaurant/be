package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.PostDailyStats;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface PostDailyStatsRepository extends Repository<PostDailyStats, UUID>, PostDailyStatsRepositoryCustom {
    @Override
    PostDailyStats save(PostDailyStats stats);

    @Override
    List<PostDailyStats> saveAll(Iterable<PostDailyStats> stats);

    @Override
    void deleteAllInBatch();

    @Override
    List<PostDailyStats> findAll();

    @Override
    int insertIfAbsent(UUID id, UUID postId, LocalDate statDate);

    @Override
    int incrementViewCount(UUID postId, LocalDate statDate);

    @Override
    int incrementLikeCount(UUID postId, LocalDate statDate);

    @Override
    int decrementLikeCount(UUID postId, LocalDate statDate);

    @Override
    int incrementCommentCount(UUID postId, LocalDate statDate);

    @Override
    int decrementCommentCount(UUID postId, LocalDate statDate);
}
