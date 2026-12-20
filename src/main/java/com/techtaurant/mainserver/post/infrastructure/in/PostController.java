package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.PostDetailReadService;
import com.techtaurant.mainserver.post.application.PostListReadService;
import com.techtaurant.mainserver.post.application.PostWriteService;
import com.techtaurant.mainserver.post.dto.CreatePostRequest;
import com.techtaurant.mainserver.post.dto.DraftListItemResponse;
import com.techtaurant.mainserver.post.dto.PostDetailResponse;
import com.techtaurant.mainserver.post.dto.PostResponse;
import com.techtaurant.mainserver.post.dto.UpdatePostRequest;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.user.enums.UserStatus;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/posts")
@Validated
@RequiredArgsConstructor
public class PostController implements PostControllerDocs {
    private final PostWriteService postWriteService;
    private final PostListReadService postListReadService;
    private final PostDetailReadService postDetailReadService;

    @ApiErrorResponses(
            posts = {PostStatus.CATEGORY_DEPTH_EXCEEDED, PostStatus.TITLE_REQUIRED, PostStatus.CONTENT_REQUIRED},
            users = {UserStatus.ID_NOT_FOUND},
            includeAuthenticationErrors = true,
            includeValidationError = true)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<PostResponse> createPost(
            @AuthenticationPrincipal UUID userId, @Valid @RequestBody CreatePostRequest request) {
        return ApiResponse.created(postWriteService.createPost(userId, request));
    }

    @ApiErrorResponses(
            posts = {
                PostStatus.POST_NOT_FOUND,
                PostStatus.CANNOT_MODIFY_OTHERS_POST,
                PostStatus.CATEGORY_DEPTH_EXCEEDED,
                PostStatus.TITLE_REQUIRED,
                PostStatus.CONTENT_REQUIRED,
            },
            includeAuthenticationErrors = true,
            includeValidationError = true)
    @PatchMapping("/{postId}")
    @Override
    public ApiResponse<PostResponse> updatePost(
            @PathVariable UUID postId,
            @Valid @RequestBody UpdatePostRequest request,
            @AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(postWriteService.updatePost(postId, request, userId));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @GetMapping("/drafts")
    @Override
    public ApiResponse<CursorPageResponse<DraftListItemResponse>> getMyDrafts(
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(postListReadService.getMyDrafts(userId, cursor, size));
    }

    @ApiErrorResponses(
            posts = {PostStatus.POST_NOT_FOUND},
            includeAuthenticationErrors = true)
    @GetMapping("/drafts/{postId}")
    @Override
    public ApiResponse<PostDetailResponse> getDraftDetail(
            @PathVariable UUID postId, @AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(postDetailReadService.getPostDetail(postId, userId));
    }

    @DeleteMapping("/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Override
    public void deletePost(@PathVariable UUID postId, @AuthenticationPrincipal UUID userId) {
        postWriteService.deletePost(postId, userId);
    }
}
