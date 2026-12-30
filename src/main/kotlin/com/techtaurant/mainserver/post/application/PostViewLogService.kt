package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.util.DateUtils
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.post.entity.PostViewLog
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostViewLogRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * 게시글 조회 로그 생성 서비스
 * 게시글 조회 이벤트를 기록하여 실시간 통계 집계를 지원합니다.
 */
@Service
class PostViewLogService(
    private val postViewLogRepository: PostViewLogRepository,
    private val postRepository: PostRepository,
    private val messageRepository: MessageRepository,
    private val userRepository: UserRepository,
    private val postDailyStatsService: PostDailyStatsService,
) {
    /**
     * 게시글 조회 로그를 생성합니다.
     * 비회원 조회도 지원하며, userId가 null인 경우 비회원으로 간주합니다.
     *
     * @param postId 조회된 게시글 ID
     * @param userId 조회한 사용자 ID (비회원인 경우 null)
     * @param ipAddress 조회한 IP 주소
     * @param userAgent 브라우저 User-Agent 정보
     * @throws ApiException 게시글이 존재하지 않는 경우 POST_NOT_FOUND
     */
    @Transactional
    fun recordView(
        postId: UUID,
        userId: UUID?,
        ipAddress: String?,
        userAgent: String?,
    ) {
        // 계정·글 삭제는 사용자, 글, 메시지 순서로, 답글 작성은 메시지, 글 순서로 잠그므로 사용자와 글의 키를 잡은 뒤 메시지, 글 순서로 바꾼다.
        val lockedUserId = userId?.takeIf(userRepository::existsByIdForKeyShare)
        val user = lockedUserId?.let { userRepository.findById(it).orElse(null) }
        if (!postRepository.existsByIdForKeyShare(postId)) {
            throw ApiException(PostStatus.POST_NOT_FOUND)
        }
        messageRepository.incrementRepresentativeViewCount(postId)
        val post = postRepository.getReferenceById(postId)

        val viewLog =
            PostViewLog(
                post = post,
                user = user,
                ipAddress = ipAddress,
                userAgent = userAgent,
            )

        val savedViewLog = postViewLogRepository.save(viewLog)

        postRepository.incrementViewCount(postId)
        postDailyStatsService.incrementViewCount(postId, DateUtils.toUtcDate(savedViewLog.createdAt))
    }
}
