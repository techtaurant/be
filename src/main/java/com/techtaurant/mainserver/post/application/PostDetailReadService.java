package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.post.dto.PostDetailAttachmentPresignedUrlResponse;
import com.techtaurant.mainserver.post.dto.PostDetailResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 게시물 상세 조회 서비스
 *
 * 게시물 상세 정보를 조회합니다.
 */
@Service
@RequiredArgsConstructor
public class PostDetailReadService {
    private final PostRepository postRepository;
    private final PostLikeLogRepository postLikeLogRepository;
    private final PostReadLogRepository postReadLogRepository;
    private final AttachmentService attachmentService;
    private final UserProfileImageResolver userProfileImageResolver;

    /**
     * 게시물 상세 정보를 조회합니다.
     * 조회 로그 기록은 POST /open-api/posts/{postId}/view-logs API가 담당하므로 여기서는 기록하지 않습니다.
     * DRAFT/PRIVATE 상태의 게시물은 작성자만 조회할 수 있습니다.
     *
     * @param postId 게시물 ID
     * @param userId 조회한 사용자 ID (비회원인 경우 null)
     * @return 게시물 상세 응답 DTO
     * @throws ApiException 게시물이 존재하지 않거나 권한이 없는 경우 POST_NOT_FOUND
     */
    @Transactional(readOnly = true)
    public PostDetailResponse getPostDetail(UUID postId, UUID userId) {
        Post post = getAccessiblePostDetailById(postId, userId);

        return toPostDetailResponse(post, userId);
    }

    /**
     * 현재 로그인 사용자가 작성한 게시물 상세 정보를 조회합니다.
     *
     * 공개 캐시 경로와 분리된 인증 전용 조회이며, 작성자 미리보기 성격이므로 조회 로그를 기록하지 않습니다.
     */
    @Transactional(readOnly = true)
    public PostDetailResponse getMyPostDetail(UUID postId, UUID userId) {
        Post post = getAccessiblePostDetailById(postId, userId);

        if (!Objects.equals(post.getAuthor().getId(), userId)) {
            throw new ApiException(PostStatus.POST_NOT_FOUND);
        }

        return toPostDetailResponse(post, userId);
    }

    @Transactional(readOnly = true)
    public Post getAccessiblePostDetailById(UUID postId, UUID userId) {
        Post post = postRepository.findPostDetailByIdForViewer(postId, userId);
        if (post == null) {
            throw new ApiException(PostStatus.POST_NOT_FOUND);
        }

        if (post.getStatus() != PostStatusEnum.PUBLISHED) {
            if (userId == null || !Objects.equals(post.getAuthor().getId(), userId)) {
                throw new ApiException(PostStatus.POST_NOT_FOUND);
            }
        }

        return post;
    }

    private PostDetailResponse toPostDetailResponse(Post post, UUID userId) {
        UUID postId = Objects.requireNonNull(post.getId());
        LikeStatus likeStatus = resolveLikeStatus(postId, userId);
        boolean isRead = resolveReadStatus(postId, userId);
        List<PostDetailAttachmentPresignedUrlResponse> attachmentPresignedUrls = getAttachmentPresignedUrls(postId);
        String authorProfileImageUrl = userProfileImageResolver.resolve(post.getAuthor());

        return PostDetailResponse.from(post, likeStatus, isRead, authorProfileImageUrl, attachmentPresignedUrls);
    }

    private LikeStatus resolveLikeStatus(UUID postId, UUID userId) {
        PostLikeLog log = userId == null ? null : postLikeLogRepository.findByPostIdAndUserId(postId, userId);

        if (log == null) {
            return LikeStatus.NONE;
        }
        if (log.getIsLiked()) {
            return LikeStatus.LIKE;
        }
        return LikeStatus.DISLIKE;
    }

    private boolean resolveReadStatus(UUID postId, UUID userId) {
        if (userId == null) {
            return false;
        }
        return postReadLogRepository.existsByPostIdAndUserId(postId, userId);
    }

    private List<PostDetailAttachmentPresignedUrlResponse> getAttachmentPresignedUrls(UUID postId) {
        return attachmentService
                .generatePresignedDownloadUrlMapByReference(postId, AttachmentReferenceType.POST)
                .entrySet()
                .stream()
                .map(entry -> PostDetailAttachmentPresignedUrlResponse.from(entry.getKey(), entry.getValue()))
                .toList();
    }
}
