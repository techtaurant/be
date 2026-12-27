package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.organization.application.getOrganization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.dto.CategoryResponse
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 카테고리 조회 서비스
 */
@Service
@Transactional(readOnly = true)
class CategoryReadService(
    private val categoryRepository: CategoryRepository,
    private val organizationRepository: OrganizationRepository,
) {
    /**
     * 카테고리 path prefix 검색
     *
     * @param userId 검색 대상 유저 ID
     * @param pathPrefix 카테고리 경로 prefix (null이면 전체 조회)
     * @return 해당 prefix로 시작하는 카테고리 목록 (게시물 수 포함)
     */
    fun searchByPath(
        userId: UUID,
        pathPrefix: String?,
        viewerId: UUID?,
    ): List<CategoryResponse> {
        val categories =
            if (pathPrefix.isNullOrBlank()) {
                categoryRepository.findByUserIdWithPostCount(userId, viewerId)
            } else {
                categoryRepository.findByUserIdAndPathPrefixWithPostCount(userId, pathPrefix, viewerId)
            }
        return categories.map { CategoryResponse.from(it) }
    }

    /**
     * 조직 카테고리 path prefix 검색
     * 조직 프로필·멤버 조회와 같이 없는 조직이면 ORGANIZATION_NOT_FOUND로 실패한다.
     *
     * @param organizationId 검색 대상 조직 ID
     * @param pathPrefix 카테고리 경로 prefix (null이면 전체 조회)
     * @return 해당 prefix로 시작하는 카테고리 목록 (게시물 수 포함)
     */
    fun searchByOrganizationPath(
        organizationId: UUID,
        pathPrefix: String?,
        viewerId: UUID?,
    ): List<CategoryResponse> {
        organizationRepository.getOrganization(organizationId)

        val categories =
            if (pathPrefix.isNullOrBlank()) {
                categoryRepository.findByOrganizationIdWithPostCount(organizationId, viewerId)
            } else {
                categoryRepository.findByOrganizationIdAndPathPrefixWithPostCount(organizationId, pathPrefix, viewerId)
            }
        return categories.map { CategoryResponse.from(it) }
    }
}
