package com.techtaurant.mainserver.attachment.infrastructure.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.base.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("첨부파일 저장 통합 테스트")
class AttachmentRepositoryCustomImplTest extends IntegrationTest {
    @Autowired
    private AttachmentRepository attachmentRepository;

    @Test
    @DisplayName("기존 첨부파일을 저장하면 모든 변경 가능 필드와 updatedAt이 DB에 반영된다")
    void saveExistingAttachmentPersistsAllMutableFields() {
        // Given
        Instant createdAt = Instant.parse("2026-07-01T00:00:00Z");
        Attachment newAttachment = Attachment.builder()
                .referenceType(AttachmentReferenceType.POST)
                .objectKey("tmp/original/image.png")
                .status(AttachmentStatus.TMP)
                .originalFileName("image.png")
                .contentType("image/png")
                .fileSize(1_024)
                .build();
        newAttachment.setCreatedAt(createdAt);
        Attachment attachment = attachmentRepository.save(newAttachment);
        UUID referenceId = UUID.randomUUID();
        attachment.setReferenceId(referenceId);
        attachment.setReferenceType(AttachmentReferenceType.USER);
        attachment.setObjectKey("users/" + referenceId + "/updated/profile.webp");
        attachment.setStatus(AttachmentStatus.CONFIRMED);
        attachment.setOriginalFileName("profile.webp");
        attachment.setContentType("image/webp");
        attachment.setFileSize(2_048);

        // When
        Attachment savedAttachment = attachmentRepository.save(attachment);

        // Then
        Attachment reloadedAttachment = singleAttachment(
                attachmentRepository.findAllById(List.of(Objects.requireNonNull(savedAttachment.getId()))));
        assertThat(reloadedAttachment.getReferenceId()).isEqualTo(referenceId);
        assertThat(reloadedAttachment.getReferenceType()).isEqualTo(AttachmentReferenceType.USER);
        assertThat(reloadedAttachment.getObjectKey()).isEqualTo("users/" + referenceId + "/updated/profile.webp");
        assertThat(reloadedAttachment.getStatus()).isEqualTo(AttachmentStatus.CONFIRMED);
        assertThat(reloadedAttachment.getOriginalFileName()).isEqualTo("profile.webp");
        assertThat(reloadedAttachment.getContentType()).isEqualTo("image/webp");
        assertThat(reloadedAttachment.getFileSize()).isEqualTo(2_048L);
        assertThat(reloadedAttachment.getCreatedAt()).isEqualTo(createdAt);
        assertThat(savedAttachment.getUpdatedAt()).isEqualTo(reloadedAttachment.getUpdatedAt());
    }

    // Kotlin의 single()처럼 원소가 정확히 하나가 아니면 같은 종류의 예외로 실패시킨다.
    private Attachment singleAttachment(List<Attachment> attachments) {
        if (attachments.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (attachments.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return attachments.get(0);
    }
}
