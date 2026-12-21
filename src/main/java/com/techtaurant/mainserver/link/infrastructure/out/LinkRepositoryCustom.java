package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.dto.LinkCursor;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.enums.LinkPeriod;
import com.techtaurant.mainserver.link.enums.LinkSortType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 공개 링크 동적 정렬/페이지네이션을 위한 커스텀 Repository
 */
public interface LinkRepositoryCustom {
    Link save(Link link);

    Link saveAndFlush(Link link);

    void delete(Link link);

    void deleteAll();

    void deleteAllInBatch();

    List<Link> findAll();

    void incrementViewCount(UUID linkId);

    void incrementLikeCount(UUID linkId);

    void decrementLikeCount(UUID linkId);

    Optional<Link> findById(UUID id);

    boolean existsById(UUID id);

    /**
     * 정렬 타입과 기간 필터를 적용해 공개 링크 ID를 정렬 순서대로 조회합니다.
     *
     * 엔티티 fetch는 호출 측에서 {@link LinkRepository#findAllByIdInWithTags}로 수행하며,
     * 이 메서드는 정렬값을 포함한 ID 목록만 반환합니다.
     *
     * @param cursor 커서 (null이면 첫 페이지)
     * @param limit 조회 개수 (hasNext 판별을 위해 보통 size + 1을 전달)
     * @param sortType 정렬 타입
     * @param period 기간 필터 (PUBLISHED는 생성일, LIKE/SAVE는 일별 집계 윈도우)
     * @param sourceCompanyUserId 출처 회사 사용자 ID 필터 (null이면 전체)
     * @param tag 태그명 필터 (null이면 전체)
     * @return 정렬 순서를 유지한 ID + 정렬값 목록
     */
    List<RankedLinkId> findPublicLinkIds(
            LinkCursor cursor,
            int limit,
            LinkSortType sortType,
            LinkPeriod period,
            UUID sourceCompanyUserId,
            String tag);

    Link findByUrl(String url);

    Link findByIdWithTags(UUID linkId);

    List<Link> findAllWithTags();

    List<Link> findAllByConnectedUserIdWithTags(UUID companyUserId);

    List<Link> findAllByIdInWithTags(List<UUID> linkIds);
}
