package com.techtaurant.mainserver.post.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "글쓰기 화면의 발행 대상 응답")
data class PostPublishTargetsResponse(
    @field:Schema(description = "내 블로그. 글 작성 요청에 organizationId를 보내지 않으면 여기에 발행됩니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val user: PostPublishTargetUserResponse,
    @field:Schema(
        description = "내가 멤버인 조직(가입한 순서). 글 작성 요청의 organizationId에 이 id를 보내면 그 조직에 발행됩니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val organizations: List<PostPublishTargetOrganizationResponse>,
)
