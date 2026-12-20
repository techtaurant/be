package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.PostReadLog;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface PostReadLogRepository extends Repository<PostReadLog, UUID>, PostReadLogRepositoryCustom {
    @Override
    PostReadLog save(PostReadLog log);

    @Override
    void delete(PostReadLog log);

    @Override
    void deleteAllInBatch();

    @Override
    Optional<PostReadLog> findById(UUID id);

    /**
     * 특정 게시물에 대한 특정 사용자의 읽음 기록을 조회합니다.
     *
     * @param postId 게시물 ID
     * @param userId 사용자 ID
     * @return 읽음 기록 (없으면 null)
     */
    @Override
    PostReadLog findByPostIdAndUserId(UUID postId, UUID userId);

    /**
     * 특정 게시물에 대한 특정 사용자의 읽음 기록 존재 여부를 확인합니다.
     *
     * @param postId 게시물 ID
     * @param userId 사용자 ID
     * @return 읽음 기록 존재 여부
     */
    @Override
    boolean existsByPostIdAndUserId(UUID postId, UUID userId);

    /**
     * 특정 사용자의 여러 게시물에 대한 읽음 기록을 일괄 조회합니다.
     * 게시물 목록에서 읽음 여부를 확인할 때 사용합니다.
     *
     * @param userId 사용자 ID
     * @param postIds 게시물 ID 목록
     * @return 읽음 기록 목록
     */
    @Override
    List<PostReadLog> findByUserIdAndPostIdIn(UUID userId, List<UUID> postIds);
}
