package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.post.application.PostLineReadService
import com.techtaurant.mainserver.post.dto.PostLinesResponse
import com.techtaurant.mainserver.security.SecurityConstants
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/posts/{postId}/lines")
class PostLineOpenApiController(
    private val postLineReadService: PostLineReadService,
) : PostLineOpenApiControllerDocs {
    @GetMapping
    override fun getPostLines(
        @PathVariable postId: UUID,
        @AuthenticationPrincipal userId: UUID?,
    ): ApiResponse<PostLinesResponse> = ApiResponse.ok(postLineReadService.getPostLines(postId, userId))
}
