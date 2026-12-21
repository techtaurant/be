package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.PostLikeLog;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface PostLikeLogRepository extends Repository<PostLikeLog, UUID>, PostLikeLogRepositoryCustom {
    @Override
    PostLikeLog save(PostLikeLog log);

    @Override
    void delete(PostLikeLog log);

    @Override
    void deleteAllInBatch();

    @Override
    Optional<PostLikeLog> findById(UUID id);
}
