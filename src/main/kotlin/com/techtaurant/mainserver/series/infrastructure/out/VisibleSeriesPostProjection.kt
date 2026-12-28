package com.techtaurant.mainserver.series.infrastructure.out

import java.time.Instant
import java.util.UUID

data class VisibleSeriesPostProjection(
    val seriesId: UUID,
    val postId: UUID,
    val rank: String,
    val postCreatedAt: Instant,
)
