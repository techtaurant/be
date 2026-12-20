package com.techtaurant.mainserver.attachment.infrastructure.out;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AttachmentRepositoryCustom {
    Attachment save(Attachment attachment);

    List<Attachment> saveAll(Iterable<Attachment> attachments);

    void deleteAll(Iterable<Attachment> attachments);

    void deleteAllInBatch();

    boolean existsById(UUID id);

    void deleteAllByReferenceIdAndReferenceType(UUID referenceId, AttachmentReferenceType referenceType);

    List<Attachment> findAllById(Iterable<UUID> ids);

    List<Attachment> findAllByIdForUpdate(Iterable<UUID> ids);

    void updateReferenceIdByIds(UUID referenceId, List<UUID> attachmentIds);

    List<Attachment> findAllUnclaimedByStatusAndCreatedAtBefore(
            AttachmentStatus status, Instant createdAtBefore, int limit);

    List<Attachment> findAllByObjectKeyInAndStatus(List<String> objectKeys, AttachmentStatus status);

    List<Attachment> findAllByReferenceIdAndReferenceType(UUID referenceId, AttachmentReferenceType referenceType);

    List<Attachment> findAllByReferenceIdAndReferenceTypeAndIdNotIn(
            UUID referenceId, AttachmentReferenceType referenceType, List<UUID> attachmentIds);

    List<Attachment> findAllByReferenceIdInAndReferenceType(
            List<UUID> referenceIds, AttachmentReferenceType referenceType);
}
