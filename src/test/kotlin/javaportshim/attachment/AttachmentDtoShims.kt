package com.techtaurant.mainserver.attachment.dto

import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun PresignedUrlRequest(
    fileName: String,
    contentType: String,
    fileSize: Long,
    referenceType: AttachmentReferenceType,
): PresignedUrlRequest =
    PresignedUrlRequest.builder()
        .fileName(fileName)
        .contentType(contentType)
        .fileSize(fileSize)
        .referenceType(referenceType)
        .build()

fun PresignedUrlRequest.copy(
    fileName: String = this.fileName,
    contentType: String = this.contentType,
    fileSize: Long = this.fileSize,
    referenceType: AttachmentReferenceType = this.referenceType,
): PresignedUrlRequest =
    toBuilder()
        .fileName(fileName)
        .contentType(contentType)
        .fileSize(fileSize)
        .referenceType(referenceType)
        .build()

fun AttachmentPreviewUrlsRequest(attachmentIds: List<UUID>): AttachmentPreviewUrlsRequest =
    AttachmentPreviewUrlsRequest.builder().attachmentIds(attachmentIds).build()
