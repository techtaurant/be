package com.techtaurant.mainserver.series.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.organization.application.getOrganization
import com.techtaurant.mainserver.organization.application.validateMember
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.series.dto.CreateSeriesRequest
import com.techtaurant.mainserver.series.dto.CreateSeriesResponse
import com.techtaurant.mainserver.series.dto.UpdateSeriesRequest
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 시리즈를 만들고 고치고 지운다.
 * 만든 사람만 수정할 수 있고, 조직 관리자는 다른 멤버의 시리즈도 삭제할 수 있습니다.
 * 조직을 떠난 생성자는 해당 조직의 시리즈를 수정하거나 삭제할 수 없습니다.
 */
@Service
class SeriesWriteService(
    private val seriesRepository: SeriesRepository,
    private val userRepository: UserRepository,
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val notificationWriteService: NotificationWriteService,
    private val seriesPermissionPolicy: SeriesPermissionPolicy,
) {
    @Transactional
    fun createSeries(
        userId: UUID,
        request: CreateSeriesRequest,
    ): CreateSeriesResponse {
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 만든 사람으로 저장하기 전에 사용자가 있는지 확인한다.
        val creator = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        request.organizationId?.let { organizationId ->
            organizationRepository.getOrganization(organizationId)
            organizationMemberRepository.validateMember(organizationId, userId)
        }

        val series =
            seriesRepository.save(
                Series(
                    creator = creator,
                    organizationId = request.organizationId,
                    title = request.title.trim(),
                    description = normalizeDescription(request.description),
                ),
            )
        return CreateSeriesResponse.from(series)
    }

    @Transactional
    fun updateSeries(
        userId: UUID,
        seriesId: UUID,
        request: UpdateSeriesRequest,
    ) {
        val series = getSeriesForUpdate(seriesId, userId, SeriesPermission::canEdit)

        if (request.title != null) {
            series.title = request.title.trim()
        }
        if (request.description != null) {
            series.description = normalizeDescription(request.description)
        }
        seriesRepository.save(series)
    }

    @Transactional
    fun deleteSeries(
        userId: UUID,
        seriesId: UUID,
    ) {
        val series = getSeriesForUpdate(seriesId, userId, SeriesPermission::canDelete)
        seriesRepository.deleteById(seriesId)

        // 관리 권한이 있는데 만든 사람이 아니면 조직 관리자가 남의 시리즈를 지운 경우다.
        val creatorId = series.creator.id!!
        if (creatorId != userId) {
            notificationWriteService.createSeriesDeletedByAdminNotification(
                actorUserId = userId,
                recipientUserId = creatorId,
                organizationId = requireNotNull(series.organizationId),
                seriesId = seriesId,
            )
        }
    }

    // 수정과 삭제가 엇갈려 지운 시리즈를 upsert로 되살리지 않도록 시리즈 행을 잠그고 읽는다.
    private fun getSeriesForUpdate(
        seriesId: UUID,
        userId: UUID,
        isAllowed: (SeriesPermission) -> Boolean,
    ): Series {
        val series = seriesRepository.findByIdForUpdate(seriesId) ?: throw ApiException(SeriesStatus.SERIES_NOT_FOUND)
        if (!isAllowed(seriesPermissionPolicy.getSeriesPermission(series, userId))) {
            if (series.creator.id == userId) {
                throw ApiException(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED)
            }
            throw ApiException(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES)
        }
        return series
    }

    private fun normalizeDescription(rawDescription: String?): String? = rawDescription?.takeIf { it.isNotBlank() }
}
