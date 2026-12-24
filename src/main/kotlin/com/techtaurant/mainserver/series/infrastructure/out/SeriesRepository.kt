package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.series.entity.Series
import java.util.UUID

interface SeriesRepository {
    fun save(series: Series): Series

    fun findById(seriesId: UUID): Series?

    fun findByIdForUpdate(seriesId: UUID): Series?

    fun findPersonalByCreatorId(creatorId: UUID): List<Series>

    fun findAllByOrganizationId(organizationId: UUID): List<Series>

    fun deleteById(seriesId: UUID)
}
