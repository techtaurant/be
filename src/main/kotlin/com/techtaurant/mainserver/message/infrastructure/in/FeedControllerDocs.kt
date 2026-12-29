package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.FeedMessageResponse
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "홈 피드", description = "홈 피드 API")
interface FeedControllerDocs {
    @Operation(
        summary = "홈 팔로잉 피드 조회",
        description =
            "팔로우한 사람의 메시지, 링크, 줄 댓글, 블로그 글과 팔로우한 조직의 이름으로 발행한 블로그 글을 조회합니다. " +
                "내가 쓴 것은 팔로우한 조직의 이름으로 발행한 글만 나오고, 차단한 사람의 것은 팔로우했어도 나오지 않습니다. " +
                "팔로우가 없으면 빈 목록입니다. 종류, 정렬, 기간, 이어 읽기와 응답은 홈 추천 피드와 같습니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    fun getFollowingFeedMessages(
        @Parameter(hidden = true) viewerId: UUID,
        @Parameter(description = "쉼표로 이은 메시지 종류(MESSAGE, POST, LINE, LINK). 생략하면 전체입니다") kinds: List<MessageKind>?,
        @Parameter(description = "정렬 기준. LATEST: 최신순(기본값), VIEW: 조회순, LIKE: 추천순, COMMENT: 댓글순") sort: FeedSortType,
        @Parameter(description = "올린 시각의 기간. WEEK: 7일, MONTH: 30일, YEAR: 365일, ALL: 전체(기본값)") period: FeedPeriod,
        @Parameter(description = "이전 응답의 nextCursor. 첫 쪽은 생략하고, 이어 읽을 때는 같은 정렬로 보냅니다") cursor: String?,
        @Parameter(description = "쪽 크기. 1부터 100까지이고 기본값은 20입니다") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<FeedMessageResponse>>
}
