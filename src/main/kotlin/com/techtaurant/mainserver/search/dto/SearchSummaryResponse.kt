package com.techtaurant.mainserver.search.dto

import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.search.enums.SearchResultType
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "종류별 검색 결과 묶음")
data class SearchSummaryResponse(
    @field:Schema(
        description = "가장 잘 맞는 결과의 종류. 그 종류 묶음의 첫 항목이 가장 잘 맞는 결과다 (결과가 하나도 없으면 null)",
        nullable = true,
    )
    val bestMatchType: SearchResultType?,
    @field:Schema(description = "글 묶음")
    val posts: SearchResultGroupResponse<SearchPostResponse>,
    @field:Schema(description = "메시지 묶음")
    val messages: SearchResultGroupResponse<MessageResponse>,
    @field:Schema(description = "링크 묶음")
    val links: SearchResultGroupResponse<SearchLinkResponse>,
    @field:Schema(description = "방 묶음")
    val rooms: SearchResultGroupResponse<SearchRoomResponse>,
    @field:Schema(description = "조직 묶음")
    val organizations: SearchResultGroupResponse<SearchOrganizationResponse>,
    @field:Schema(description = "사람 묶음")
    val users: SearchResultGroupResponse<SearchUserResponse>,
)
