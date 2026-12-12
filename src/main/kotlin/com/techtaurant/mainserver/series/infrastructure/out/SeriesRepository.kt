package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.series.entity.Series
import java.util.UUID

interface SeriesRepository {
    fun save(series: Series): Series

    fun findById(seriesId: UUID): Series?

    fun findByIdForUpdate(seriesId: UUID): Series?

    fun findAllByOwnerUserId(ownerUserId: UUID): List<Series>

    fun findAllByOwnerOrganizationId(ownerOrganizationId: UUID): List<Series>

    // 글이 담긴 시리즈를 만든 순서대로 돌려준다.
    fun findAllByPostId(postId: UUID): List<Series>

    fun deleteById(seriesId: UUID)
}
