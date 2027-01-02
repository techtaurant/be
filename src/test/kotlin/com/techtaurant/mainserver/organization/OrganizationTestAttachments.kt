package com.techtaurant.mainserver.organization

import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import java.util.UUID

// 조직 테스트마다 같은 첨부 저장 코드를 복사하지 않으려고 한 곳에 둔다.
fun AttachmentRepository.saveTestAttachment(
    referenceId: UUID? = null,
    referenceType: AttachmentReferenceType = AttachmentReferenceType.ORGANIZATION,
    objectKey: String = "tmp/${UUID.randomUUID()}/logo.png",
    status: AttachmentStatus = AttachmentStatus.TMP,
    uploaderId: UUID? = null,
): Attachment =
    save(
        Attachment(
            referenceId = referenceId,
            referenceType = referenceType,
            objectKey = objectKey,
            status = status,
            originalFileName = "logo.png",
            contentType = "image/png",
            fileSize = 1024L,
            uploaderId = uploaderId,
        ),
    )
