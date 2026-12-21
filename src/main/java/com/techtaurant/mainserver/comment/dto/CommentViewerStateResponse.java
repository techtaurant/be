package com.techtaurant.mainserver.comment.dto;

import com.techtaurant.mainserver.common.enums.LikeStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "댓글 로그인 사용자 상태 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CommentViewerStateResponse {
    @Schema(description = "댓글 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID commentId;

    @Schema(description = "로그인한 사용자의 좋아요 상태", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    LikeStatus likeStatus;

    @Schema(description = "로그인한 사용자가 차단한 작성자의 댓글인지 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isBanned;
}
