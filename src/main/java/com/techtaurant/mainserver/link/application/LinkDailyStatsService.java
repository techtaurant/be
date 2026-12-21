package com.techtaurant.mainserver.link.application;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.link.infrastructure.out.LinkDailyStatsRepository;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class LinkDailyStatsService {
    private final LinkDailyStatsRepository linkDailyStatsRepository;

    public void incrementViewCount(UUID linkId, LocalDate statDate) {
        applyDailyStatsChange(linkId, statDate, linkDailyStatsRepository::incrementViewCount);
    }

    public void incrementLikeCount(UUID linkId, LocalDate statDate) {
        applyDailyStatsChange(linkId, statDate, linkDailyStatsRepository::incrementLikeCount);
    }

    public void decrementLikeCount(UUID linkId, LocalDate statDate) {
        applyDailyStatsChange(linkId, statDate, linkDailyStatsRepository::decrementLikeCount);
    }

    public void incrementSaveCount(UUID linkId, LocalDate statDate) {
        applyDailyStatsChange(linkId, statDate, linkDailyStatsRepository::incrementSaveCount);
    }

    public void decrementSaveCount(UUID linkId, LocalDate statDate) {
        linkDailyStatsRepository.decrementSaveCount(linkId, statDate);
    }

    private void applyDailyStatsChange(UUID linkId, LocalDate statDate, BiFunction<UUID, LocalDate, Integer> changeFn) {
        if (changeFn.apply(linkId, statDate) == 0) {
            linkDailyStatsRepository.insertIfAbsent(UuidCreator.getTimeOrderedEpoch(), linkId, statDate);
            changeFn.apply(linkId, statDate);
        }
    }
}
