package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.post.application.PostDetailReadService
import com.techtaurant.mainserver.post.application.PostDraftWriteService
import com.techtaurant.mainserver.post.application.PostListReadService
import com.techtaurant.mainserver.post.application.PostWriteService
import com.techtaurant.mainserver.post.dto.CreatePostRequest
import com.techtaurant.mainserver.post.dto.DraftListItemResponse
import com.techtaurant.mainserver.post.dto.PostDetailResponse
import com.techtaurant.mainserver.post.dto.PostResponse
import com.techtaurant.mainserver.post.dto.SavePostDraftRequest
import com.techtaurant.mainserver.post.dto.SavedPostDraftResponse
import com.techtaurant.mainserver.post.dto.UpdatePostRequest
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.TagStatus
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/posts")
@Validated
class PostController(
    private val postWriteService: PostWriteService,
    private val postDraftWriteService: PostDraftWriteService,
    private val postListReadService: PostListReadService,
    private val postDetailReadService: PostDetailReadService,
) : PostControllerDocs {
    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        posts = [
            PostStatus.CATEGORY_DEPTH_EXCEEDED,
            PostStatus.TITLE_REQUIRED,
            PostStatus.CONTENT_REQUIRED,
            PostStatus.CANNOT_ADD_SELF_AS_COAUTHOR,
            PostStatus.COAUTHOR_NOT_MUTUAL_FOLLOW,
            PostStatus.COAUTHOR_NOT_ORGANIZATION_MEMBER,
        ],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES, SeriesStatus.SERIES_POST_NOT_ALLOWED],
        tags = [TagStatus.TAG_COUNT_EXCEEDED, TagStatus.TAG_NAME_TOO_LONG],
        users = [UserStatus.ID_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    override fun createPost(
        @AuthenticationPrincipal userId: UUID,
        @Valid @RequestBody request: CreatePostRequest,
    ): ApiResponse<PostResponse> {
        return ApiResponse.created(postWriteService.createPost(userId, request))
    }

    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_NOT_FOUND, OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        posts = [
            PostStatus.POST_NOT_FOUND,
            PostStatus.CANNOT_MODIFY_OTHERS_POST,
            PostStatus.CATEGORY_DEPTH_EXCEEDED,
            PostStatus.TITLE_REQUIRED,
            PostStatus.CONTENT_REQUIRED,
            PostStatus.CANNOT_REVERT_TO_DRAFT,
            PostStatus.CANNOT_CHANGE_ORGANIZATION,
            PostStatus.CANNOT_MODIFY_COAUTHORS,
            PostStatus.CANNOT_ADD_SELF_AS_COAUTHOR,
            PostStatus.COAUTHOR_NOT_MUTUAL_FOLLOW,
            PostStatus.COAUTHOR_NOT_ORGANIZATION_MEMBER,
        ],
        series = [SeriesStatus.SERIES_NOT_FOUND, SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES, SeriesStatus.SERIES_POST_NOT_ALLOWED],
        tags = [TagStatus.TAG_COUNT_EXCEEDED, TagStatus.TAG_NAME_TOO_LONG],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    @PatchMapping("/{postId}")
    override fun updatePost(
        @PathVariable postId: UUID,
        @Valid @RequestBody request: UpdatePostRequest,
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<PostResponse> {
        return ApiResponse.ok(postWriteService.updatePost(postId, request, userId))
    }

    @ApiErrorResponses(users = [UserStatus.ID_NOT_FOUND], includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping("/drafts")
    @ResponseStatus(HttpStatus.CREATED)
    override fun createDraft(
        @AuthenticationPrincipal userId: UUID,
        @Valid @RequestBody request: SavePostDraftRequest,
    ): ApiResponse<SavedPostDraftResponse> = ApiResponse.created(postDraftWriteService.createDraft(userId, request))

    @ApiErrorResponses(
        organizations = [OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED],
        posts = [PostStatus.POST_NOT_FOUND],
        includeAuthenticationErrors = true,
        includeValidationError = true,
    )
    @PutMapping("/drafts/{postId}")
    override fun replaceDraft(
        @PathVariable postId: UUID,
        @Valid @RequestBody request: SavePostDraftRequest,
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<SavedPostDraftResponse> = ApiResponse.ok(postDraftWriteService.replaceDraft(postId, request, userId))

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @GetMapping("/drafts")
    override fun getMyDrafts(
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<CursorPageResponse<DraftListItemResponse>> {
        return ApiResponse.ok(postListReadService.getMyDrafts(userId, cursor, size))
    }

    @ApiErrorResponses(posts = [PostStatus.POST_NOT_FOUND, PostStatus.POST_DELETED], includeAuthenticationErrors = true)
    @GetMapping("/drafts/{postId}")
    override fun getDraftDetail(
        @PathVariable postId: UUID,
        @AuthenticationPrincipal userId: UUID,
    ): ApiResponse<PostDetailResponse> {
        return ApiResponse.ok(postDetailReadService.getPostDetail(postId, userId))
    }

    @DeleteMapping("/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    override fun deletePost(
        @PathVariable postId: UUID,
        @AuthenticationPrincipal userId: UUID,
    ) {
        postWriteService.deletePost(postId, userId)
    }
}
