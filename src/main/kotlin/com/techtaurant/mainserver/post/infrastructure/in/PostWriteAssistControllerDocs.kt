package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.dto.PostCoauthorCandidateResponse
import com.techtaurant.mainserver.post.dto.PostPublishTargetsResponse
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "게시물", description = "게시물 API")
interface PostWriteAssistControllerDocs {
    @Operation(
        summary = "글 발행 대상 조회",
        description = "글쓰기 화면에서 고를 발행 위치로 내 블로그와 내가 멤버인 조직(로고, 역할)을 가입한 순서대로 봅니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(users = [UserStatus.USER_NOT_FOUND], includeAuthenticationErrors = true)
    fun getPublishTargets(
        @Parameter(hidden = true) userId: UUID,
    ): ApiResponse<PostPublishTargetsResponse>

    @Operation(
        summary = "공동 저자 후보 조회",
        description =
            "내가 팔로우하거나 나를 팔로우하는 사용자를 팔로우 관계 라벨(MUTUAL/FOLLOWING/FOLLOWER)과 함께 봅니다. " +
                "state가 ADDABLE인 사용자만 글 작성·수정의 coauthorIds로 지정할 수 있고, 아니면 막힌 이유(NOT_MUTUAL_FOLLOW/NOT_ORGANIZATION_MEMBER)입니다. " +
                "지정할 수 있는 사용자가 먼저 나오고, 한 글의 공동 저자는 최대 10명입니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    fun getCoauthorCandidates(
        @Parameter(hidden = true) userId: UUID,
        @Parameter(description = "이름 검색어(대소문자 무시 부분 일치). 보내지 않으면 팔로우 관계인 사용자 전체") name: String?,
        @Parameter(description = "조직 글을 쓸 때 그 조직 ID. 보내면 그 조직 멤버만 지정할 수 있고, 내가 그 조직 멤버여야 합니다") organizationId: UUID?,
    ): ApiResponse<List<PostCoauthorCandidateResponse>>
}
