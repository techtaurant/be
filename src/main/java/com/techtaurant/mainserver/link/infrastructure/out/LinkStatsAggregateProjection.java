package com.techtaurant.mainserver.link.infrastructure.out;

import java.util.UUID;

public interface LinkStatsAggregateProjection {
    UUID getLinkId();

    long getViewCount();

    long getLikeCount();

    long getSaveCount();
}
