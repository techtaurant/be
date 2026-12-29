package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.FeedMessageResponse
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "홈 피드", description = "홈 피드 API")
interface FeedOpenApiControllerDocs {
    @Operation(
        summary = "홈 추천 피드 조회",
        description =
            "모든 방의 메시지, 링크, 줄 댓글, 블로그 글을 종류와 기간으로 골라 정한 순서로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "답글, 지운 메시지, 공개하지 않은 글의 메시지, 로그인 사용자가 차단한 사람의 메시지는 나오지 않습니다. " +
                "추천 수, 댓글 수, 조회 수는 지금까지 쌓인 값이고, 기간은 메시지를 올린 시각만 거릅니다. 수가 0인 메시지도 나옵니다. " +
                "종류, 정렬, 기간에 모르는 값을 보내면 400입니다. 읽을 수 없는 커서나 다른 정렬에서 받은 커서를 보내면 빈 쪽을 돌려줍니다",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
        includeValidationError = true,
    )
    fun getFeedMessages(
        @Parameter(hidden = true) viewerId: UUID?,
        @Parameter(
            description =
                "메시지 종류를 쉼표로 이어 보냅니다. MESSAGE: 메시지, POST: 블로그 글, LINE: 줄 댓글, LINK: 링크. " +
                    "생략하거나 비우면 전체입니다. 답글은 피드에 없어 REPLY만 보내면 빈 목록입니다",
        ) kinds: List<MessageKind>?,
        @Parameter(
            description =
                "정렬 기준. LATEST: 최신순(기본값), VIEW: 조회순, LIKE: 추천에서 비추천을 뺀 수의 순서, " +
                    "COMMENT: 답글의 답글까지 센 댓글 수의 순서. 수가 같으면 최신순입니다",
        ) sort: FeedSortType,
        @Parameter(
            description = "메시지를 올린 시각의 기간. WEEK: 지금부터 7일, MONTH: 30일, YEAR: 365일, ALL: 전체(기본값)",
        ) period: FeedPeriod,
        @Parameter(description = "이전 응답의 nextCursor. 첫 쪽은 생략하고, 이어 읽을 때는 같은 정렬로 보냅니다") cursor: String?,
        @Parameter(description = "쪽 크기. 1부터 100까지이고 기본값은 20입니다") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<FeedMessageResponse>>
}
