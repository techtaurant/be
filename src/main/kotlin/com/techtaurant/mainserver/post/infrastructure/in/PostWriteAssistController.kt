package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.post.application.PostCoauthorCandidateReadService
import com.techtaurant.mainserver.post.application.PostPublishTargetReadService
import com.techtaurant.mainserver.post.dto.PostCoauthorCandidateResponse
import com.techtaurant.mainserver.post.dto.PostPublishTargetsResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

// 글쓰기 화면이 발행 위치와 공동 저자 후보를 그릴 때 쓰는 조회 API다.
@RestController
@RequestMapping("${SecurityConstants.API_PREFIX}/users/me")
class PostWriteAssistController(
    private val postPublishTargetReadService: PostPublishTargetReadService,
    private val postCoauthorCandidateReadService: PostCoauthorCandidateReadService,
) : PostWriteAssistControllerDocs {
    @GetMapping("/publish-targets")
    override fun getPublishTargets(
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<PostPublishTargetsResponse> {
        return ApiResponse.ok(postPublishTargetReadService.getPublishTargets(userId))
    }

    @GetMapping("/coauthor-candidates")
    override fun getCoauthorCandidates(
        @AuthenticationPrincipal userId: UUID,
        @RequestParam(required = false) name: String?,
        @RequestParam(required = false) organizationId: UUID?,
    ): ApiResponse<List<PostCoauthorCandidateResponse>> {
        return ApiResponse.ok(postCoauthorCandidateReadService.getCoauthorCandidates(userId, name, organizationId))
    }
}
