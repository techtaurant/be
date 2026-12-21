package com.techtaurant.mainserver.comment.application;

import com.techtaurant.mainserver.comment.dto.CommentListResponse;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.user.application.BannedUserMaskingService;
import com.techtaurant.mainserver.user.application.UserBanService;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import com.techtaurant.mainserver.user.entity.User;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CommentResponseAssembler {
    private final UserBanService userBanService;
    private final BannedUserMaskingService bannedUserMaskingService;
    private final UserProfileImageResolver userProfileImageResolver;

    public List<CommentListResponse> assemble(
            List<Comment> comments, Map<UUID, LikeStatus> likeStatusMap, UUID userId) {
        if (comments.isEmpty()) {
            return Collections.emptyList();
        }

        Set<UUID> bannedUserIds = userBanService.getBannedUserIds(userId);
        Map<UUID, User> unbannedAuthorById = new LinkedHashMap<>();
        for (Comment comment : comments) {
            User author = comment.getAuthor();
            if (!bannedUserIds.contains(author.getId())) {
                unbannedAuthorById.putIfAbsent(author.getId(), author);
            }
        }
        Map<UUID, String> authorProfileImageUrlByUserId =
                resolveAuthorProfileImageUrlByUserId(new ArrayList<>(unbannedAuthorById.values()));

        List<CommentListResponse> responses = new ArrayList<>();
        for (Comment comment : comments) {
            LikeStatus likeStatus = likeStatusMap.get(Objects.requireNonNull(comment.getId()));
            if (likeStatus == null) {
                likeStatus = LikeStatus.NONE;
            }
            if (!bannedUserIds.contains(comment.getAuthor().getId())) {
                String authorProfileImageUrl =
                        authorProfileImageUrlByUserId.get(comment.getAuthor().getId());
                if (authorProfileImageUrl == null) {
                    authorProfileImageUrl = comment.getAuthor().getFallbackProfileImageUrl();
                }
                responses.add(CommentListResponse.from(comment, likeStatus, authorProfileImageUrl));
            } else {
                responses.add(CommentListResponse.fromMasked(
                        comment,
                        likeStatus,
                        bannedUserMaskingService.maskAuthorId(
                                Objects.requireNonNull(comment.getAuthor().getId())),
                        bannedUserMaskingService.maskAuthorName(
                                Objects.requireNonNull(comment.getAuthor().getId())),
                        bannedUserMaskingService.maskCommentContent(Objects.requireNonNull(comment.getId()))));
            }
        }
        return responses;
    }

    private Map<UUID, String> resolveAuthorProfileImageUrlByUserId(List<User> authors) {
        return userProfileImageResolver.resolve(authors);
    }
}
