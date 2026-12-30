package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.search.dto.SearchLinkResponse
import com.techtaurant.mainserver.search.dto.SearchOrganizationResponse
import com.techtaurant.mainserver.search.dto.SearchPostResponse
import com.techtaurant.mainserver.search.dto.SearchRoomResponse
import com.techtaurant.mainserver.search.dto.SearchSummaryResponse
import com.techtaurant.mainserver.search.dto.SearchUserResponse
import com.techtaurant.mainserver.security.jwt.JwtStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

@Tag(name = "검색", description = "검색 API")
interface SearchOpenApiControllerDocs {
    @Operation(
        summary = "전체 탭 묶음 검색",
        description =
            "글, 메시지, 링크, 방, 조직, 사람을 한 번에 찾아 종류마다 앞 3개와 맞는 전체 수, 가장 잘 맞는 결과의 종류를 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "묶음의 순서와 찾는 칸은 종류별 검색 목록과 같습니다. " +
                "가장 잘 맞는 종류는 각 묶음의 첫 항목 가운데 이름이나 제목이 검색어와 가장 잘 맞는 것이며, 같으면 글, 메시지, 링크, 방, 조직, 사람 순서로 앞선 종류입니다. " +
                "로그인 사용자가 차단한 사람과 그 사람의 글, 대화, 답글은 제외합니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchSummary(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<SearchSummaryResponse>

    @Operation(
        summary = "글 검색",
        description =
            "제목, 부제, 본문, 카테고리 경로에 검색어가 든 공개 글을 커서 기반 페이지네이션으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "제목이 검색어와 같은 글, 검색어로 시작하는 글, 제목 가운데에 든 글, 제목 이외의 칸에만 든 글 순서이며 그 안에서는 최신순입니다. " +
                "대소문자를 가리지 않고, 한 글자 검색어는 제목에서만 찾습니다. " +
                "로그인 사용자가 차단한 작성자의 글은 제외합니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchPosts(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<CursorPageResponse<SearchPostResponse>>

    @Operation(
        summary = "메시지 검색",
        description =
            "본문, 이어 쓴 문단, 줄 댓글이 인용한 줄과 답글을 대소문자 구분 없이 검색합니다. 한 글자로는 결과가 없습니다. " +
                "대화마다 맨 위 메시지 하나를 그 메시지를 올린 시각의 최신순으로 보여 줍니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "지운 메시지와 답글, 공개하지 않은 글의 대화는 제외합니다. 로그인하면 차단한 사람의 대화와 답글을 제외하고 내 추천과 리포스트 상태를 함께 줍니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchMessages(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략, 해석할 수 없으면 빈 페이지)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<CursorPageResponse<MessageResponse>>

    @Operation(
        summary = "링크 검색",
        description =
            "제목, 정규화한 주소에서 https://를 뺀 부분, 설명에 검색어가 든 링크를 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "제목이 검색어와 같은 링크, 검색어로 시작하는 링크, 제목 가운데에 든 링크, 주소나 설명에만 든 링크 순서이며 그 안에서는 최신순입니다. " +
                "대소문자를 가리지 않고, 한 글자 검색어는 제목에서만 찾습니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchLinks(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략, 해석할 수 없으면 빈 페이지)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<SearchLinkResponse>>

    @Operation(
        summary = "방 검색",
        description =
            "방 목록에 보이는 방 중 이름이나 소개에 검색어가 든 방을 커서 기반 페이지네이션으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "이름이 검색어와 같은 방, 검색어로 시작하는 방, 이름 가운데에 든 방, 소개에만 든 방 순서이며 그 안에서는 최신순입니다. " +
                "대소문자를 가리지 않고, 한 글자 검색어는 이름에서만 찾습니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchRooms(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략, 해석할 수 없으면 빈 페이지)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<SearchRoomResponse>>

    @Operation(
        summary = "조직 검색",
        description =
            "이름이나 소개에 검색어가 든 조직을 커서 기반 페이지네이션으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "이름이 검색어와 같은 조직, 검색어로 시작하는 조직, 이름 가운데에 든 조직, 소개에만 든 조직 순서이며 그 안에서는 최신순입니다. " +
                "대소문자를 가리지 않고, 한 글자 검색어는 이름에서만 찾습니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchOrganizations(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<SearchOrganizationResponse>>

    @Operation(
        summary = "사람 검색",
        description =
            "이름에 검색어가 든 사람을 커서 기반 페이지네이션으로 조회합니다. 비로그인 사용자도 조회할 수 있습니다. " +
                "이름이 검색어와 같은 사람, 검색어로 시작하는 사람, 이름 가운데에 든 사람 순서이며 그 안에서는 최신순입니다. " +
                "대소문자를 가리지 않고, 로그인 사용자가 차단한 사람은 제외합니다.",
    )
    @SwaggerApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorResponses(
        includeValidationError = true,
        jwts = [JwtStatus.ACCESS_TOKEN_EXPIRED],
    )
    fun getSearchUsers(
        @Parameter(description = "검색어 (1-100자, 앞뒤 공백은 떼고 찾는다)", required = true)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") cursor: String?,
        @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) size: Int,
        @Parameter(hidden = true) viewerId: UUID?,
    ): ApiResponse<CursorPageResponse<SearchUserResponse>>
}
