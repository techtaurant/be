package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.lock.DistributedLock;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.post.dto.CreatePostRequest;
import com.techtaurant.mainserver.post.dto.PostResponse;
import com.techtaurant.mainserver.post.dto.UpdatePostRequest;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostWriteService {
    private static final int MAX_CATEGORY_DEPTH = 5;

    private final PostRepository postRepository;
    private final CategoryRepository categoryRepository;
    private final TagWriteService tagWriteService;
    private final UserRepository userRepository;
    private final UserFollowRepository userFollowRepository;
    private final DistributedLock distributedLock;
    private final AttachmentService attachmentService;
    private final NotificationWriteService notificationWriteService;

    /**
     * 게시물을 생성합니다.
     * 카테고리/태그 생성 시 락과 트랜잭션이 함께 관리되며, 게시물 저장은 별도 트랜잭션에서 수행됩니다.
     * DRAFT 상태일 경우 빈 제목/본문에 기본값을 설정하고, PUBLISHED/PRIVATE 상태일 경우 제목/본문이 필수입니다.
     * 썸네일은 상태와 무관하게 저장하며, DRAFT는 첨부를 확정하지 않으므로 tmp 경로의 미확정 첨부를 그대로 가리킵니다.
     *
     * @param userId 작성자 ID
     * @param request 게시물 생성 요청
     * @return 생성된 게시물 응답
     * @throws ApiException 카테고리 depth 초과 시 CATEGORY_DEPTH_EXCEEDED, 필수 필드 누락 시 TITLE_REQUIRED/CONTENT_REQUIRED
     */
    @Transactional
    public PostResponse createPost(UUID userId, CreatePostRequest request) {
        User author = findUserById(userId);
        PostStatusEnum status = request.getStatus() == null ? PostStatusEnum.PUBLISHED : request.getStatus();

        String title;
        if (request.getTitle() == null || UnicodeWhitespace.isBlank(request.getTitle())) {
            if (status == PostStatusEnum.DRAFT) {
                title = "새 게시물";
            } else {
                throw new ApiException(PostStatus.TITLE_REQUIRED);
            }
        } else {
            title = request.getTitle();
        }

        String content;
        if (request.getContent() == null || UnicodeWhitespace.isBlank(request.getContent())) {
            if (status == PostStatusEnum.DRAFT) {
                content = "Empty";
            } else {
                throw new ApiException(PostStatus.CONTENT_REQUIRED);
            }
        } else {
            content = request.getContent();
        }

        Category category = resolveCategory(request.getCategoryPath(), author);
        Set<Tag> tags = resolvePostTags(request.getTags());

        Post post = Post.builder()
                .title(title)
                .content(content)
                .author(author)
                .category(category)
                .status(status)
                .build();
        post.replaceTags(tags);

        if (request.getCreatedAt() != null) {
            post.setCreatedAt(request.getCreatedAt());
        }

        boolean isDraft = status == PostStatusEnum.DRAFT;
        List<UUID> attachmentIds = mergeAttachmentIds(
                filterAttachmentIdsIncludedInContent(post.referencedAttachmentIds(), request.getAttachmentIds()),
                request.getThumbnailAttachmentId());
        Post savedPost = postRepository.save(post);

        // thumbnail_image는 attachments를 참조하는 FK라, 존재하지 않는 첨부 ID가 오면
        // 존재 검증보다 먼저 쓰일 경우 NOT_FOUND 대신 FK 위반으로 실패한다.
        // 따라서 첨부 존재가 확인된 뒤에 썸네일을 저장한다.
        if (isDraft) {
            // DRAFT는 확정하지 않고 소유만 기록해 첨부를 tmp 경로에 남긴다.
            // 확정하면 objectKey가 tmp/에서 벗어나 재진입 시 TMP 미리보기 URL 발급이 거절된다.
            attachmentService.claimTmpAttachments(
                    Objects.requireNonNull(savedPost.getId()), AttachmentReferenceType.POST, attachmentIds);
        } else {
            attachmentService.confirmAttachmentsByIds(
                    Objects.requireNonNull(savedPost.getId()), AttachmentReferenceType.POST, attachmentIds);
        }

        savedPost.setThumbnailImage(request.getThumbnailAttachmentId());
        savedPost.setUpdatedAt(postRepository.updateThumbnailImage(
                Objects.requireNonNull(savedPost.getId()), savedPost.getThumbnailImage()));

        if (status == PostStatusEnum.PUBLISHED) {
            createFollowerPostNotification(savedPost);
        }

        return PostResponse.from(savedPost);
    }

    /**
     * 게시물을 수정합니다.
     * 요청에 포함된 필드만 업데이트하며, 작성자 권한을 검증합니다.
     * 상태 전환 시 DRAFT를 제외한 상태는 제목과 본문이 필수입니다.
     * DRAFT 상태에서는 생성 경로와 동일하게 첨부 확정과 orphan 정리 없이 첨부 소유와 썸네일만 기록합니다.
     * 본문, 첨부 목록, 썸네일 중 하나라도 전달되면 본문 참조와 현재 썸네일을 기준으로 orphan 첨부를 정리합니다.
     *
     * @param postId 게시물 ID
     * @param request 게시물 수정 요청
     * @param userId 요청 사용자 ID
     * @return 수정된 게시물 응답
     * @throws ApiException 게시물 없음(POST_NOT_FOUND), 권한 없음(CANNOT_MODIFY_OTHERS_POST), 필수 필드 누락(TITLE_REQUIRED/CONTENT_REQUIRED)
     */
    @Transactional
    public PostResponse updatePost(UUID postId, UpdatePostRequest request, UUID userId) {
        Post post = postRepository.findPostByIdWithAuthorForUpdate(postId);
        if (post == null) {
            throw new ApiException(PostStatus.POST_NOT_FOUND);
        }

        if (!Objects.equals(post.getAuthor().getId(), userId)) {
            throw new ApiException(PostStatus.CANNOT_MODIFY_OTHERS_POST);
        }

        if (request.getTitle() != null) {
            post.setTitle(request.getTitle());
        }
        if (request.getContent() != null) {
            post.setContent(request.getContent());
        }
        if (request.getCategoryPath() != null) {
            post.setCategory(resolveCategory(request.getCategoryPath(), post.getAuthor()));
        }
        if (request.getTags() != null) {
            post.replaceTags(resolvePostTags(request.getTags()));
        }

        if (request.getStatus() != null) {
            PostStatusEnum newStatus = request.getStatus();
            if (newStatus != PostStatusEnum.DRAFT) {
                if (UnicodeWhitespace.isBlank(post.getTitle())) {
                    throw new ApiException(PostStatus.TITLE_REQUIRED);
                }
                if (UnicodeWhitespace.isBlank(post.getContent())) {
                    throw new ApiException(PostStatus.CONTENT_REQUIRED);
                }
            }
            post.setStatus(newStatus);
        }

        PostStatusEnum newStatus = request.getStatus() == null ? post.getStatus() : request.getStatus();
        if (newStatus != PostStatusEnum.DRAFT) {
            // 썸네일 교체도 이전 썸네일의 참조를 끊으므로 본문·첨부 목록 변경과 같은 정리 대상으로 본다.
            // 그렇지 않으면 본문에 없던 이전 썸네일이 확정 상태로 남아 상세 조회의 첨부 URL 목록에 계속 노출된다.
            boolean isAttachmentReferenceChanged = request.getContent() != null
                    || request.getAttachmentIds() != null
                    || request.getThumbnailAttachmentId() != null;

            if (isAttachmentReferenceChanged) {
                List<UUID> attachmentIdsReferencedInContent = post.referencedAttachmentIds();

                // 확정은 S3 복사를 일으키므로 썸네일과 본문 첨부를 한 번에 넘긴다.
                // 나눠 호출하면 앞선 호출이 S3를 바꾼 뒤 뒤 호출의 검증이 실패할 수 있고,
                // 그때 롤백된 DB와 이미 변경된 S3가 어긋난다.
                if (request.getAttachmentIds() != null || request.getThumbnailAttachmentId() != null) {
                    attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            mergeAttachmentIds(
                                    filterAttachmentIdsIncludedInContent(
                                            attachmentIdsReferencedInContent, request.getAttachmentIds()),
                                    request.getThumbnailAttachmentId()));
                }

                if (request.getThumbnailAttachmentId() != null) {
                    post.setThumbnailImage(request.getThumbnailAttachmentId());
                }

                attachmentService.deleteOrphanedAttachmentsByIds(
                        postId,
                        AttachmentReferenceType.POST,
                        mergeAttachmentIds(attachmentIdsReferencedInContent, post.getThumbnailImage()));
            }
        } else {
            // DRAFT는 확정하지 않고 소유만 기록한다. 확정하면 objectKey가 tmp/에서 벗어나
            // 재진입 시 TMP 미리보기 URL 발급이 거절된다.
            // 본문에서 참조가 끊긴 첨부는 여기서 지우지 않는다. 편집 중 되돌리기를 막게 되고,
            // 발행 시 orphan 정리와 보관 기간 배치가 그 역할을 이미 맡고 있다.
            attachmentService.claimTmpAttachments(
                    postId,
                    AttachmentReferenceType.POST,
                    mergeAttachmentIds(
                            filterAttachmentIdsIncludedInContent(
                                    post.referencedAttachmentIds(), request.getAttachmentIds()),
                            request.getThumbnailAttachmentId()));

            if (request.getThumbnailAttachmentId() != null) {
                post.setThumbnailImage(request.getThumbnailAttachmentId());
            }
        }

        Post savedPost = postRepository.save(post);
        return PostResponse.from(savedPost);
    }

    /**
     * 게시물을 삭제합니다.
     * 연관된 S3 첨부파일과 DB 레코드를 함께 삭제합니다.
     *
     * @param postId 게시물 ID
     * @param userId 요청 사용자 ID
     * @throws ApiException 게시물 없음(POST_NOT_FOUND), 권한 없음(CANNOT_MODIFY_OTHERS_POST)
     */
    @Transactional
    public void deletePost(UUID postId, UUID userId) {
        Post post = postRepository.findPostByIdWithAuthorForUpdate(postId);
        if (post == null) {
            throw new ApiException(PostStatus.POST_NOT_FOUND);
        }

        if (!Objects.equals(post.getAuthor().getId(), userId)) {
            throw new ApiException(PostStatus.CANNOT_MODIFY_OTHERS_POST);
        }

        post.setThumbnailImage(null);
        attachmentService.deleteAttachmentsByReference(postId, AttachmentReferenceType.POST);
        postRepository.delete(post);
    }

    private User findUserById(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));
    }

    private void createFollowerPostNotification(Post post) {
        UUID authorId = post.getAuthor().getId();
        if (authorId == null) {
            return;
        }
        List<UUID> followerIds = userFollowRepository.findFollowerIdsByFollowingId(authorId);
        if (followerIds.isEmpty()) {
            return;
        }

        notificationWriteService.createFollowerPostNotification(
                authorId, followerIds, Objects.requireNonNull(post.getId()), null);
    }

    private List<UUID> filterAttachmentIdsIncludedInContent(
            List<UUID> attachmentIdsReferencedInContent, List<UUID> requestedAttachmentIds) {
        List<UUID> attachmentIds = requestedAttachmentIds == null ? Collections.emptyList() : requestedAttachmentIds;
        return attachmentIds.stream()
                .distinct()
                .filter(attachmentId -> attachmentIdsReferencedInContent.contains(attachmentId))
                .toList();
    }

    private List<UUID> mergeAttachmentIds(List<UUID> attachmentIds, UUID thumbnailAttachmentId) {
        List<UUID> mergedAttachmentIds = new ArrayList<>(attachmentIds);
        if (thumbnailAttachmentId != null) {
            mergedAttachmentIds.add(thumbnailAttachmentId);
        }
        return mergedAttachmentIds.stream().distinct().toList();
    }

    /**
     * 카테고리 경로를 파싱하여 해당 카테고리를 반환합니다.
     * 존재하지 않는 카테고리는 자동으로 생성되며, 동시성 제어를 위해 락을 사용합니다.
     *
     * @param categoryPath 카테고리 경로 (예: "java/spring")
     * @param user 카테고리 소유자
     * @return 카테고리 엔티티 (경로가 없으면 null)
     */
    private Category resolveCategory(String categoryPath, User user) {
        if (categoryPath == null || UnicodeWhitespace.isBlank(categoryPath)) {
            return null;
        }

        List<String> pathSegments = Arrays.stream(categoryPath.split("/", -1))
                .filter(pathSegment -> !UnicodeWhitespace.isBlank(pathSegment))
                .toList();

        if (pathSegments.isEmpty()) {
            return null;
        }

        if (pathSegments.size() > MAX_CATEGORY_DEPTH) {
            throw new ApiException(PostStatus.CATEGORY_DEPTH_EXCEEDED);
        }

        String totalPath = "";
        Category parentCategory = null;

        for (int index = 0; index < pathSegments.size(); index++) {
            String curPathSegment = pathSegments.get(index);
            totalPath = totalPath.isEmpty() ? curPathSegment : totalPath + "/" + curPathSegment;

            String lockKey = "category:" + user.getId() + ":" + totalPath;
            // 람다는 값이 바뀌는 지역 변수를 캡처할 수 없어, 이번 단계의 경로·부모·깊이를 바뀌지 않는 변수에 담아 넘긴다.
            String currentPath = totalPath;
            Category currentParentCategory = parentCategory;
            int currentDepth = index + 1;
            parentCategory = distributedLock.withLockAndTransaction(lockKey, () -> {
                Category existingCategory = categoryRepository.findByUserAndPath(user, currentPath);
                if (existingCategory != null) {
                    return existingCategory;
                }
                return categoryRepository.save(Category.builder()
                        .user(user)
                        .name(curPathSegment)
                        .path(currentPath)
                        .depth(currentDepth)
                        .parent(currentParentCategory)
                        .build());
            });
        }

        return parentCategory;
    }

    private Set<Tag> resolvePostTags(List<String> tagNames) {
        List<String> postTagNames = tagNames == null ? Collections.emptyList() : tagNames;
        return tagWriteService.resolveTags(postTagNames.stream()
                .map(tagName -> tagName.toLowerCase(Locale.ROOT))
                .toList());
    }
}
