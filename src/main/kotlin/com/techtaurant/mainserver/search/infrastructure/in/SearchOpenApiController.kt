package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.search.application.SearchReadService
import com.techtaurant.mainserver.search.dto.SearchLinkResponse
import com.techtaurant.mainserver.search.dto.SearchOrganizationResponse
import com.techtaurant.mainserver.search.dto.SearchPostResponse
import com.techtaurant.mainserver.search.dto.SearchRoomResponse
import com.techtaurant.mainserver.search.dto.SearchSummaryResponse
import com.techtaurant.mainserver.search.dto.SearchUserResponse
import com.techtaurant.mainserver.security.SecurityConstants
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/search")
@Validated
class SearchOpenApiController(
    private val searchReadService: SearchReadService,
) : SearchOpenApiControllerDocs {
    @GetMapping
    override fun getSearchSummary(
        @RequestParam(required = false)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<SearchSummaryResponse> = ApiResponse.ok(searchReadService.getSearchSummary(requireNotNull(keyword), viewerId))

    @GetMapping("/posts")
    override fun getSearchPosts(
        @RequestParam(required = false)
        @NotBlank
        // @NotBlank는 전각 공백을, \s는 U+001C~U+001F를 공백으로 보지 않아 섞어 쓰면 빈 검색어가 된다.
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<CursorPageResponse<SearchPostResponse>> =
        ApiResponse.ok(searchReadService.getSearchPosts(requireNotNull(keyword), cursor, size, viewerId))

    @GetMapping("/messages")
    override fun getSearchMessages(
        @RequestParam(required = false)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<CursorPageResponse<MessageResponse>> =
        ApiResponse.ok(searchReadService.getSearchMessages(requireNotNull(keyword), cursor, size, viewerId))

    @GetMapping("/links")
    override fun getSearchLinks(
        @RequestParam(required = false)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<SearchLinkResponse>> =
        ApiResponse.ok(searchReadService.getSearchLinks(requireNotNull(keyword), cursor, size))

    @GetMapping("/rooms")
    override fun getSearchRooms(
        @RequestParam(required = false)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<SearchRoomResponse>> =
        ApiResponse.ok(searchReadService.getSearchRooms(requireNotNull(keyword), cursor, size))

    @GetMapping("/organizations")
    override fun getSearchOrganizations(
        @RequestParam(required = false)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
    ): ApiResponse<CursorPageResponse<SearchOrganizationResponse>> =
        ApiResponse.ok(searchReadService.getSearchOrganizations(requireNotNull(keyword), cursor, size))

    @GetMapping("/users")
    override fun getSearchUsers(
        @RequestParam(required = false)
        @NotBlank
        @Pattern(regexp = "(?sU).*[^\\s\\x1C-\\x1F].*", message = "{jakarta.validation.constraints.NotBlank.message}")
        @Size(max = 100)
        keyword: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<CursorPageResponse<SearchUserResponse>> =
        ApiResponse.ok(searchReadService.getSearchUsers(requireNotNull(keyword), cursor, size, viewerId))
}
