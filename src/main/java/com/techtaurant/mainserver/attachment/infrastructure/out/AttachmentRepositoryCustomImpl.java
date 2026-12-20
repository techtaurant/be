package com.techtaurant.mainserver.attachment.infrastructure.out;

import static com.techtaurant.mainserver.common.jooq.PostgresEnumValue.postgresEnumValue;
import static com.techtaurant.mainserver.jooq.tables.Attachments.ATTACHMENTS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.jooq.tables.records.AttachmentsRecord;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AttachmentRepositoryCustomImpl implements AttachmentRepository {
    private final DSLContext dsl;

    @Override
    public Attachment save(Attachment attachment) {
        UUID id = attachment.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            attachment.setId(id);
        }
        OffsetDateTime now = Instant.now().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
        dsl.insertInto(ATTACHMENTS)
                .set(ATTACHMENTS.ID, id)
                .set(ATTACHMENTS.REFERENCE_ID, attachment.getReferenceId())
                .set(
                        ATTACHMENTS.REFERENCE_TYPE,
                        postgresEnumValue("attachment_reference_type", attachment.getReferenceType()))
                .set(ATTACHMENTS.OBJECT_KEY, attachment.getObjectKey())
                .set(ATTACHMENTS.STATUS, postgresEnumValue("attachment_status", attachment.getStatus()))
                .set(ATTACHMENTS.ORIGINAL_FILE_NAME, attachment.getOriginalFileName())
                .set(ATTACHMENTS.CONTENT_TYPE, attachment.getContentType())
                .set(ATTACHMENTS.FILE_SIZE, attachment.getFileSize())
                .set(ATTACHMENTS.CREATED_AT_UTC, attachment.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(ATTACHMENTS.UPDATED_AT_UTC, now)
                .onConflict(ATTACHMENTS.ID)
                .doUpdate()
                .set(ATTACHMENTS.REFERENCE_ID, attachment.getReferenceId())
                .set(
                        ATTACHMENTS.REFERENCE_TYPE,
                        postgresEnumValue("attachment_reference_type", attachment.getReferenceType()))
                .set(ATTACHMENTS.STATUS, postgresEnumValue("attachment_status", attachment.getStatus()))
                .set(ATTACHMENTS.OBJECT_KEY, attachment.getObjectKey())
                .set(ATTACHMENTS.ORIGINAL_FILE_NAME, attachment.getOriginalFileName())
                .set(ATTACHMENTS.CONTENT_TYPE, attachment.getContentType())
                .set(ATTACHMENTS.FILE_SIZE, attachment.getFileSize())
                .set(ATTACHMENTS.UPDATED_AT_UTC, now)
                .execute();
        attachment.setUpdatedAt(now.toInstant());
        return attachment;
    }

    @Override
    public List<Attachment> saveAll(Iterable<Attachment> attachments) {
        List<Attachment> savedAttachments = new ArrayList<>();
        for (Attachment attachment : attachments) {
            savedAttachments.add(save(attachment));
        }
        return savedAttachments;
    }

    @Override
    public void deleteAll(Iterable<Attachment> attachments) {
        List<UUID> ids = new ArrayList<>();
        for (Attachment attachment : attachments) {
            UUID id = attachment.getId();
            if (id != null) {
                ids.add(id);
            }
        }
        if (!ids.isEmpty()) {
            dsl.deleteFrom(ATTACHMENTS).where(ATTACHMENTS.ID.in(ids)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(ATTACHMENTS).execute();
    }

    @Override
    public boolean existsById(UUID id) {
        return dsl.fetchExists(ATTACHMENTS, ATTACHMENTS.ID.eq(id));
    }

    @Override
    public void deleteAllByReferenceIdAndReferenceType(UUID referenceId, AttachmentReferenceType referenceType) {
        dsl.deleteFrom(ATTACHMENTS)
                .where(referenceCondition(referenceId, referenceType))
                .execute();
    }

    @Override
    public List<Attachment> findAllById(Iterable<UUID> ids) {
        List<UUID> attachmentIds = new ArrayList<>();
        ids.forEach(attachmentIds::add);
        return attachmentIds.isEmpty() ? List.of() : fetchAttachments(ATTACHMENTS.ID.in(attachmentIds));
    }

    @Override
    public List<Attachment> findAllByIdForUpdate(Iterable<UUID> ids) {
        Set<UUID> attachmentIds = new LinkedHashSet<>();
        ids.forEach(attachmentIds::add);
        if (attachmentIds.isEmpty()) {
            return List.of();
        } else {
            return dsl.selectFrom(ATTACHMENTS)
                    .where(ATTACHMENTS.ID.in(attachmentIds))
                    .orderBy(ATTACHMENTS.ID)
                    .forUpdate()
                    .fetch()
                    .map(record -> toAttachment(record));
        }
    }

    @Override
    public void updateReferenceIdByIds(UUID referenceId, List<UUID> attachmentIds) {
        if (attachmentIds.isEmpty()) {
            return;
        }
        OffsetDateTime now = Instant.now().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
        dsl.update(ATTACHMENTS)
                .set(ATTACHMENTS.REFERENCE_ID, referenceId)
                .set(ATTACHMENTS.UPDATED_AT_UTC, now)
                .where(ATTACHMENTS.ID.in(attachmentIds))
                .execute();
    }

    @Override
    public List<Attachment> findAllUnclaimedByStatusAndCreatedAtBefore(
            AttachmentStatus status, Instant createdAtBefore, int limit) {
        return dsl.selectFrom(ATTACHMENTS)
                .where(
                        // 컬럼을 캐스팅하면 idx_attachments_unclaimed_status_created_at의 선두 컬럼과 형태가 달라져 인덱스가 선택되지 않는다.
                        ATTACHMENTS
                                .STATUS
                                .eq(postgresEnumValue("attachment_status", status))
                                .and(ATTACHMENTS.REFERENCE_ID.isNull())
                                .and(ATTACHMENTS.CREATED_AT_UTC.lt(createdAtBefore.atOffset(ZoneOffset.UTC))))
                .orderBy(ATTACHMENTS.CREATED_AT_UTC.asc())
                .limit(limit)
                .fetch()
                .map(record -> toAttachment(record));
    }

    @Override
    public List<Attachment> findAllByObjectKeyInAndStatus(List<String> objectKeys, AttachmentStatus status) {
        if (objectKeys.isEmpty()) {
            return List.of();
        } else {
            return fetchAttachments(ATTACHMENTS
                    .OBJECT_KEY
                    .in(objectKeys)
                    .and(ATTACHMENTS.STATUS.cast(String.class).eq(status.name())));
        }
    }

    @Override
    public List<Attachment> findAllByReferenceIdAndReferenceType(
            UUID referenceId, AttachmentReferenceType referenceType) {
        return fetchAttachments(referenceCondition(referenceId, referenceType));
    }

    @Override
    public List<Attachment> findAllByReferenceIdAndReferenceTypeAndIdNotIn(
            UUID referenceId, AttachmentReferenceType referenceType, List<UUID> attachmentIds) {
        return fetchAttachments(referenceCondition(referenceId, referenceType)
                .and(attachmentIds.isEmpty() ? DSL.trueCondition() : ATTACHMENTS.ID.notIn(attachmentIds)));
    }

    @Override
    public List<Attachment> findAllByReferenceIdInAndReferenceType(
            List<UUID> referenceIds, AttachmentReferenceType referenceType) {
        if (referenceIds.isEmpty()) {
            return List.of();
        } else {
            return fetchAttachments(ATTACHMENTS
                    .REFERENCE_ID
                    .in(referenceIds)
                    .and(ATTACHMENTS.REFERENCE_TYPE.cast(String.class).eq(referenceType.name())));
        }
    }

    private Condition referenceCondition(UUID referenceId, AttachmentReferenceType referenceType) {
        return ATTACHMENTS
                .REFERENCE_ID
                .eq(referenceId)
                .and(ATTACHMENTS.REFERENCE_TYPE.cast(String.class).eq(referenceType.name()));
    }

    private List<Attachment> fetchAttachments(Condition condition) {
        return dsl.selectFrom(ATTACHMENTS).where(condition).fetch().map(record -> toAttachment(record));
    }

    private Attachment toAttachment(AttachmentsRecord record) {
        Attachment attachment = Attachment.builder()
                .referenceId(record.getReferenceId())
                .referenceType(AttachmentReferenceType.valueOf(
                        requireNotNull(record.getReferenceType()).toString()))
                .objectKey(requireNotNull(record.getObjectKey()))
                .status(AttachmentStatus.valueOf(
                        requireNotNull(record.getStatus()).toString()))
                .originalFileName(requireNotNull(record.getOriginalFileName()))
                .contentType(requireNotNull(record.getContentType()))
                .fileSize(requireNotNull(record.getFileSize()))
                .build();
        attachment.setId(requireNotNull(record.getId()));
        attachment.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        attachment.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return attachment;
    }

    // Kotlin requireNotNull과 같은 예외(IllegalArgumentException)와 메시지를 유지한다.
    private static <T> T requireNotNull(T value) {
        if (value == null) {
            throw new IllegalArgumentException("Required value was null.");
        }
        return value;
    }
}
