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
 * 개인 시리즈는 주인만 고치고 지운다. 조직 시리즈는 그 조직 멤버인 만든 사람과 조직 관리자가 고치고 지우며,
 * 조직을 떠난 만든 사람은 조직 글과 마찬가지로 고치거나 지울 수 없다.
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
        val ownerOrganization =
            request.organizationId?.let { organizationId ->
                organizationRepository.getOrganization(organizationId).also {
                    organizationMemberRepository.validateMember(organizationId, userId)
                }
            }

        val series =
            seriesRepository.save(
                Series(
                    ownerUser = if (ownerOrganization == null) creator else null,
                    ownerOrganization = ownerOrganization,
                    creator = creator,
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
        val series = getManageableSeriesForUpdate(seriesId, userId)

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
        val series = getManageableSeriesForUpdate(seriesId, userId)
        seriesRepository.deleteById(seriesId)

        // 관리 권한이 있는데 만든 사람이 아니면 조직 관리자가 남의 시리즈를 지운 경우다.
        val creatorId = series.creator.id!!
        if (creatorId != userId) {
            notificationWriteService.createSeriesDeletedByAdminNotification(
                actorUserId = userId,
                recipientUserId = creatorId,
                organizationId = series.ownerOrganization!!.id!!,
                seriesId = seriesId,
            )
        }
    }

    // 수정과 삭제가 엇갈려 지운 시리즈를 upsert로 되살리지 않도록 시리즈 행을 잠그고 읽는다.
    private fun getManageableSeriesForUpdate(
        seriesId: UUID,
        userId: UUID,
    ): Series {
        val series = seriesRepository.findByIdForUpdate(seriesId) ?: throw ApiException(SeriesStatus.SERIES_NOT_FOUND)

        val ownerOrganizationId = series.ownerOrganization?.id
        if (ownerOrganizationId == null) {
            if (series.ownerUser?.id != userId) {
                throw ApiException(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES)
            }
            return series
        }

        val requesterRole = organizationMemberRepository.findByOrganizationIdAndUserId(ownerOrganizationId, userId)?.role
        val isCreator = series.creator.id == userId
        val canManage = seriesPermissionPolicy.decideSeriesPermission(series, userId, requesterRole).canManage
        if (!canManage) {
            // 자기 시리즈인데 거절됐다면 조직을 떠난 만든 사람이므로 남의 시리즈와 구분해 알려 준다.
            val deniedStatus = if (isCreator) OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED else SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES
            throw ApiException(deniedStatus)
        }
        return series
    }

    private fun normalizeDescription(rawDescription: String?): String? = rawDescription?.takeIf { it.isNotBlank() }
}
