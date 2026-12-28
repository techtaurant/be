package com.techtaurant.mainserver.series.infrastructure.out

import java.time.Instant
import java.util.UUID

data class VisibleSeriesNavigationPostProjection(
    val seriesId: UUID,
    val postId: UUID,
    val title: String,
    val postCreatedAt: Instant,
    val characterCount: Int,
)
