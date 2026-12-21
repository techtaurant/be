package com.techtaurant.mainserver.attachment.entity

import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun Attachment(
    referenceId: UUID? = null,
    referenceType: AttachmentReferenceType,
    objectKey: String,
    status: AttachmentStatus,
    originalFileName: String,
    contentType: String,
    fileSize: Long,
): Attachment =
    Attachment.builder()
        .referenceId(referenceId)
        .referenceType(referenceType)
        .objectKey(objectKey)
        .status(status)
        .originalFileName(originalFileName)
        .contentType(contentType)
        .fileSize(fileSize)
        .build()
