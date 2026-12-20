package com.techtaurant.mainserver.attachment.infrastructure.in;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.dto.AttachmentPreviewUrlResponse;
import com.techtaurant.mainserver.attachment.dto.AttachmentPreviewUrlsRequest;
import com.techtaurant.mainserver.attachment.dto.PresignedUrlRequest;
import com.techtaurant.mainserver.attachment.dto.PresignedUrlResponse;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/attachments")
@Validated
@RequiredArgsConstructor
public class AttachmentController implements AttachmentControllerDocs {
    private final AttachmentService attachmentService;

    @PostMapping("/preview-urls")
    @Override
    public ApiResponse<List<AttachmentPreviewUrlResponse>> issueTmpPreviewUrls(
            @AuthenticationPrincipal UUID userId, @Valid @RequestBody AttachmentPreviewUrlsRequest request) {
        return ApiResponse.ok(attachmentService.issueTmpPreviewUrls(request));
    }

    @GetMapping("/{attachmentId}/preview-url")
    @Override
    public ApiResponse<AttachmentPreviewUrlResponse> issueTmpPreviewUrl(
            @AuthenticationPrincipal UUID userId, @PathVariable UUID attachmentId) {
        return ApiResponse.ok(attachmentService.issueTmpPreviewUrl(attachmentId));
    }

    @PostMapping("/presigned-url")
    @Override
    public ApiResponse<PresignedUrlResponse> issuePresignedUploadUrl(
            @AuthenticationPrincipal UUID userId, @Valid @RequestBody PresignedUrlRequest request) {
        return ApiResponse.ok(attachmentService.issuePresignedUploadUrl(request));
    }
}
