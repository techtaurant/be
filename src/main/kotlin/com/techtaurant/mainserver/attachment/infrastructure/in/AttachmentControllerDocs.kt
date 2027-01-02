package com.techtaurant.mainserver.attachment.infrastructure.`in`

import com.techtaurant.mainserver.attachment.dto.AttachmentPreviewUrlResponse
import com.techtaurant.mainserver.attachment.dto.AttachmentPreviewUrlsRequest
import com.techtaurant.mainserver.attachment.dto.PresignedUrlRequest
import com.techtaurant.mainserver.attachment.dto.PresignedUrlResponse
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.swagger.ApiCommonBadRequestUnknownAndAuthenticationRequired
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID
import io.swagger.v3.oas.annotations.responses.ApiResponse as SwaggerApiResponse

private const val TMP_PREVIEW_ACCESS =
    "연결 전에는 이미지를 올린 사용자가, 글에 연결한 뒤에는 작성자와 공동 저자가 미리 볼 수 있습니다. " +
        "에이전트가 작성한 글은 해당 에이전트의 운영자도 미리 볼 수 있습니다."

@Tag(name = "Attachment", description = "첨부파일 API")
interface AttachmentControllerDocs {
    @Operation(
        summary = "임시 첨부파일 미리보기 URL 일괄 발급",
        description = "TMP 상태 첨부파일 여러 건의 GET Presigned URL을 한 번에 발급합니다. $TMP_PREVIEW_ACCESS",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "임시 첨부파일 미리보기 URL 일괄 발급 성공",
    )
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    @ApiErrorCodeResponse(DefaultStatus::class, ["NOT_FOUND"])
    fun issueTmpPreviewUrls(
        userId: UUID,
        @Valid request: AttachmentPreviewUrlsRequest,
    ): ApiResponse<List<AttachmentPreviewUrlResponse>>

    @Operation(
        summary = "임시 첨부파일 미리보기 URL 발급",
        description = "TMP 상태 첨부파일의 GET Presigned URL을 발급합니다. $TMP_PREVIEW_ACCESS",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "임시 첨부파일 미리보기 URL 발급 성공",
    )
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    @ApiErrorCodeResponse(DefaultStatus::class, ["NOT_FOUND"])
    fun issueTmpPreviewUrl(
        userId: UUID,
        @Parameter(description = "미리보기할 TMP Attachment ID") attachmentId: UUID,
    ): ApiResponse<AttachmentPreviewUrlResponse>

    @Operation(
        summary = "Presigned URL 발급",
        description =
            "S3 직접 업로드를 위한 PUT Presigned URL을 발급합니다. " +
                "업로드 후에는 응답의 attachmentId를 게시물 content에 삽입하세요. " +
                "objectKey는 업로드 대상 S3 경로일 뿐이며, 확정 시점에 경로가 바뀌므로 content에 넣으면 안 됩니다.",
    )
    @SwaggerApiResponse(
        responseCode = "200",
        description = "Presigned URL 발급 성공",
    )
    @ApiCommonBadRequestUnknownAndAuthenticationRequired
    fun issuePresignedUploadUrl(
        userId: UUID,
        @Valid request: PresignedUrlRequest,
    ): ApiResponse<PresignedUrlResponse>
}
