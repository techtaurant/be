package com.techtaurant.mainserver.attachment.application

import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.presigner.S3Presigner
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.
// 생성자 shim에 타입 파라미터를 둔 것은 위치 인자 호출이 Java 생성자로 가게 하려는 것이다. 제네릭이 아닌 후보가 우선하므로 이름 붙인 인자 호출만 이 함수로 온다.

fun <T : AttachmentRepository> AttachmentService(
    attachmentRepository: T,
    s3StorageService: S3StorageService,
    presignedUrlExpireMinutes: Long,
): AttachmentService = AttachmentService(attachmentRepository, s3StorageService, presignedUrlExpireMinutes)

fun <T : S3Client> S3StorageService(
    s3Client: T,
    s3Presigner: S3Presigner,
    bucketName: String,
): S3StorageService = S3StorageService(s3Client, s3Presigner, bucketName)

fun AttachmentService.claimTmpAttachments(
    referenceId: UUID,
    referenceType: AttachmentReferenceType,
    attachmentIds: List<UUID>,
) = this.claimTmpAttachments(referenceId, referenceType, attachmentIds)

fun AttachmentService.confirmAttachmentsByIds(
    referenceId: UUID,
    referenceType: AttachmentReferenceType,
    attachmentIds: List<UUID>,
) = this.confirmAttachmentsByIds(referenceId, referenceType, attachmentIds)

fun AttachmentService.deleteOrphanedAttachmentsByIds(
    referenceId: UUID,
    referenceType: AttachmentReferenceType,
    keepAttachmentIds: List<UUID>,
) = this.deleteOrphanedAttachmentsByIds(referenceId, referenceType, keepAttachmentIds)

fun S3StorageService.generatePresignedUploadUrl(
    objectKey: String,
    contentType: String,
    fileSize: Long,
    expireMinutes: Long,
): String = this.generatePresignedUploadUrl(objectKey, contentType, fileSize, expireMinutes)
