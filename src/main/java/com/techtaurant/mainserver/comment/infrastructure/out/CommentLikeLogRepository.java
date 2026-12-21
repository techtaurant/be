package com.techtaurant.mainserver.comment.infrastructure.out;

import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface CommentLikeLogRepository extends Repository<CommentLikeLog, UUID>, CommentLikeLogRepositoryCustom {
    @Override
    CommentLikeLog save(CommentLikeLog log);

    @Override
    void delete(CommentLikeLog log);
}
