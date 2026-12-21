package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.link.dto.LinkStatsResponse;
import com.techtaurant.mainserver.link.infrastructure.out.LinkDailyStatsRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkStatsAggregateProjection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class LinkStatsReadService {
    private final LinkDailyStatsRepository linkDailyStatsRepository;

    public List<LinkStatsResponse> getLinkStats(List<UUID> linkIds) {
        List<UUID> normalizedLinkIds = linkIds.stream().distinct().toList();
        if (normalizedLinkIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, LinkStatsAggregateProjection> statsByLinkId =
                linkDailyStatsRepository.aggregateStatsByLinkIds(normalizedLinkIds).stream()
                        .collect(Collectors.toMap(
                                LinkStatsAggregateProjection::getLinkId,
                                stats -> stats,
                                (first, second) -> second,
                                LinkedHashMap::new));

        return normalizedLinkIds.stream()
                .map(statsByLinkId::get)
                .filter(Objects::nonNull)
                .map(stats -> LinkStatsResponse.builder()
                        .linkId(stats.getLinkId())
                        .viewCount(stats.getViewCount())
                        .likeCount(stats.getLikeCount())
                        .saveCount(stats.getSaveCount())
                        .build())
                .toList();
    }
}
