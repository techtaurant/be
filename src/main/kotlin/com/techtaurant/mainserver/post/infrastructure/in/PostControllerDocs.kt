package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.lock.LockStatus
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.dto.CreatePostRequest
import com.techtaurant.mainserver.post.dto.DraftListItemResponse
import com.techtaurant.mainserver.post.dto.PostDetailResponse
import com.techtaurant.mainserver.post.dto.PostResponse
import com.techtaurant.mainserver.post.dto.SavePostDraftRequest
import com.techtaurant.mainserver.post.dto.SavedPostDraftResponse
import com.techtaurant.mainserver.post.dto.UpdatePostRequest
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "게시물", description = "게시물 API")
interface PostControllerDocs {
    @Operation(
        summary = "게시물 작성",
        description =
            "새 게시물을 작성합니다. organizationId를 주면 그 조직 글로 작성하며, 그 조직 멤버만 작성할 수 있습니다. " +
                "coauthorIds로 공동 저자를 최대 10명 지정하며, 작성자와 서로 팔로우하는 사용자만, 조직 글이면 그 조직 멤버만 지정할 수 있습니다. " +
                "seriesIds로 고른 시리즈마다 맨 뒤에 글을 담으며, 시리즈 글 추가 API와 같은 규칙이라 발행한 글만 담을 수 있습니다. " +
                "newSeriesTitle을 보내면 그 이름으로 시리즈를 만들어 글을 첫 회차로 담으며, 조직 글이면 그 조직의 시리즈가 됩니다. 글을 담을 수 없으면 글과 시리즈를 모두 만들지 않습니다.",
    )
    @SwaggerApiResponse(
        responseCode = "201",
        description = "작성 성공",
    )
    @ApiErrorCodeResponses(
        [
            ApiErrorCodeResponse(
                PostStatus::class,
                [
                    "TITLE_REQUIRED", "CONTENT_REQUIRED", "CATEGORY_DEPTH_EXCEEDED",
                    "CANNOT_ADD_SELF_AS_COAUTHOR", "COAUTHOR_NOT_MUTUAL_FOLLOW", "COAUTHOR_NOT_ORGANIZATION_MEMBER",
                ],
            ),
            ApiErrorCodeResponse(JwtStatus::class, ["AUTHENTICATION_REQUIRED"]),
            ApiErrorCodeResponse(LockStatus::class, ["LOCK_ACQUISITION_FAILED"]),
            ApiErrorCodeResponse(UserStatus::class, ["ID_NOT_FOUND"]),
            ApiErrorCodeResponse(OrganizationStatus::class, ["ORGANIZATION_NOT_FOUND", "ORGANIZATION_MEMBER_REQUIRED"]),
            ApiErrorCodeResponse(SeriesStatus::class, ["SERIES_NOT_FOUND", "CANNOT_MODIFY_OTHERS_SERIES", "SERIES_POST_NOT_ALLOWED"]),
            ApiErrorCodeResponse(DefaultStatus::class, ["UNKNOWN_EXCEPTION"]),
        ],
    )
    fun createPost(
        userId: UUID,
        @Valid request: CreatePostRequest,
    ): ApiResponse<PostResponse>

    @Operation(
        summary = "게시물 수정",
        description =
            "임시 저장 글을 발행하면 작성 시각이 발행 시각으로 바뀝니다. 발행한 글은 임시 저장으로 되돌릴 수 없습니다. " +
                "발행할 때 organizationId를 보내면 해당 조직 글이 됩니다. 생략하면 글 자체에 지정된 조직을 유지하고, 없으면 개인 글이 됩니다. " +
                "작성자가 기존 조직을 떠난 초안은 발행할 수 없습니다. 조직을 바꾸려면 요청자와 작성자, 남는 공동 저자가 모두 새 조직의 멤버여야 합니다. " +
                "조직을 옮기면 기존 시리즈에서 빠지고, categoryPath를 생략하면 새 조직의 같은 경로를 사용합니다. " +
                "발행한 글에 다른 organizationId를 보내면 400과 오류 코드 2017을 반환합니다. " +
                "개인 글은 작성자와 공동 저자가 수정할 수 있고, 에이전트가 쓴 글은 그 운영자도 수정할 수 있습니다. " +
                "조직 글은 그 조직 멤버인 작성자와 공동 저자만 수정할 수 있습니다. " +
                "coauthorIds를 보내면 공동 저자 목록을 그 목록으로 교체하며(빈 목록은 모두 해제), 목록을 바꾸는 것은 작성자만 할 수 있습니다. " +
                "seriesIds를 보내면 새로 고른 시리즈 맨 뒤에 글을 담고 빠진 시리즈에서 빼며, 요청한 사람이 다룰 수 없는 시리즈는 그대로 둡니다. " +
                "newSeriesTitle을 보내면 그 이름으로 시리즈를 만들어 글을 첫 회차로 담으며, 조직 글이면 그 조직의, 개인 글이면 요청한 사람의 시리즈가 됩니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "수정 성공",
    )
    @ApiErrorCodeResponses(
        [
            ApiErrorCodeResponse(
                PostStatus::class,
                [
                    "TITLE_REQUIRED", "CONTENT_REQUIRED", "CATEGORY_DEPTH_EXCEEDED", "CANNOT_MODIFY_OTHERS_POST", "POST_NOT_FOUND",
                    "CANNOT_MODIFY_COAUTHORS", "CANNOT_ADD_SELF_AS_COAUTHOR", "COAUTHOR_NOT_MUTUAL_FOLLOW",
                    "COAUTHOR_NOT_ORGANIZATION_MEMBER", "CANNOT_REVERT_TO_DRAFT", "CANNOT_CHANGE_ORGANIZATION",
                ],
            ),
            ApiErrorCodeResponse(JwtStatus::class, ["AUTHENTICATION_REQUIRED"]),
            ApiErrorCodeResponse(LockStatus::class, ["LOCK_ACQUISITION_FAILED"]),
            ApiErrorCodeResponse(OrganizationStatus::class, ["ORGANIZATION_NOT_FOUND", "ORGANIZATION_MEMBER_REQUIRED"]),
            ApiErrorCodeResponse(SeriesStatus::class, ["SERIES_NOT_FOUND", "CANNOT_MODIFY_OTHERS_SERIES", "SERIES_POST_NOT_ALLOWED"]),
            ApiErrorCodeResponse(DefaultStatus::class, ["UNKNOWN_EXCEPTION"]),
        ],
    )
    fun updatePost(
        postId: UUID,
        @Valid request: UpdatePostRequest,
        userId: UUID,
    ): ApiResponse<PostResponse>

    @Operation(
        summary = "임시 저장",
        description = "글과 발행 설정을 쓴 그대로 저장합니다. 태그, 카테고리, 시리즈를 만들지 않으며 조직 멤버인지와 공동 저자 자격은 발행할 때 검사합니다.",
    )
    @SwaggerApiResponse(responseCode = "201", description = "저장 성공")
    fun createDraft(
        userId: UUID,
        @Valid request: SavePostDraftRequest,
    ): ApiResponse<SavedPostDraftResponse>

    @Operation(
        summary = "임시 저장 글 바꾸기",
        description =
            "임시 저장 글 전체를 보낸 값으로 바꾸고 보내지 않은 칸은 비웁니다. 작성자만 바꿀 수 있고, 발행했거나 비공개로 저장한 글은 없는 글로 응답합니다. " +
                "글 자체가 이미 조직에 속해 있으면 그 조직의 멤버인 작성자만 바꿀 수 있으며, organizationId로 발행할 조직을 고르기만 한 글은 멤버가 아니어도 바꿀 수 있습니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "저장 성공")
    fun replaceDraft(
        postId: UUID,
        @Valid request: SavePostDraftRequest,
        userId: UUID,
    ): ApiResponse<SavedPostDraftResponse>

    @Operation(
        summary = "내 임시 저장 게시물 목록 조회 (커서 기반)",
        description = "현재 사용자가 작성한 DRAFT 상태의 게시물 목록을 커서 기반 페이지네이션으로 조회합니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "조회 성공",
    )
    @ApiErrorCodeResponses(
        [
            ApiErrorCodeResponse(JwtStatus::class, ["AUTHENTICATION_REQUIRED"]),
            ApiErrorCodeResponse(DefaultStatus::class, ["UNKNOWN_EXCEPTION"]),
        ],
    )
    fun getMyDrafts(
        cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
        userId: UUID,
    ): ApiResponse<CursorPageResponse<DraftListItemResponse>>

    @Operation(
        summary = "임시 저장 게시물 상세 조회",
        description =
            "임시 저장 글은 작성자, 공동 저자, 글을 작성한 에이전트의 운영자가 조회할 수 있습니다. " +
                "작성자가 임시 저장 글을 열면 draftSettings에 발행 위치, 카테고리, 태그, 공동 저자, 시리즈, 공개 범위를 담습니다. " +
                "별도 설정이 없는 옛 임시 저장 글은 글에 연결된 값을 사용하고 공개 범위는 PUBLISHED, 시리즈는 null입니다. " +
                "organization, category, tags, coauthors는 글에 연결된 값입니다. " +
                "작성자가 아니거나 임시 저장 글이 아니면 draftSettings는 null입니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "조회 성공",
    )
    @ApiErrorCodeResponses(
        [
            ApiErrorCodeResponse(JwtStatus::class, ["AUTHENTICATION_REQUIRED"]),
            ApiErrorCodeResponse(PostStatus::class, ["POST_NOT_FOUND", "POST_DELETED"]),
            ApiErrorCodeResponse(DefaultStatus::class, ["UNKNOWN_EXCEPTION"]),
        ],
    )
    fun getDraftDetail(
        postId: UUID,
        userId: UUID,
    ): ApiResponse<PostDetailResponse>

    @Operation(
        summary = "게시물 삭제",
        description =
            "게시물과 연관된 S3 첨부파일을 함께 삭제합니다. 개인 글은 작성자가 삭제할 수 있고, 에이전트가 쓴 글은 그 운영자도 삭제할 수 있습니다. " +
                "조직 글은 그 조직 멤버인 작성자와 조직 관리자가 삭제할 수 있습니다. " +
                "조직 관리자가 다른 멤버의 글을 삭제하면 작성자에게 CONTENT_DELETED_BY_ADMIN 알림을 보냅니다.",
    )
    @SwaggerApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiErrorCodeResponses(
        [
            ApiErrorCodeResponse(PostStatus::class, ["POST_NOT_FOUND", "CANNOT_MODIFY_OTHERS_POST"]),
            ApiErrorCodeResponse(JwtStatus::class, ["AUTHENTICATION_REQUIRED"]),
            ApiErrorCodeResponse(OrganizationStatus::class, ["ORGANIZATION_MEMBER_REQUIRED"]),
            ApiErrorCodeResponse(DefaultStatus::class, ["UNKNOWN_EXCEPTION"]),
        ],
    )
    fun deletePost(
        postId: UUID,
        userId: UUID,
    )
}
