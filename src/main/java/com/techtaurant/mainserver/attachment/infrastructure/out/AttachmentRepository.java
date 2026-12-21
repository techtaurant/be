package com.techtaurant.mainserver.attachment.infrastructure.out;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface AttachmentRepository extends Repository<Attachment, UUID>, AttachmentRepositoryCustom {
    @Override
    Attachment save(Attachment attachment);

    @Override
    List<Attachment> saveAll(Iterable<Attachment> attachments);

    @Override
    void deleteAll(Iterable<Attachment> attachments);

    @Override
    void deleteAllInBatch();

    @Override
    boolean existsById(UUID id);

    @Override
    List<Attachment> findAllById(Iterable<UUID> ids);

    /**
     * 첨부 확정 트랜잭션 동안 요청된 첨부 행을 ID 순서로 잠급니다.
     *
     * @param ids 잠글 첨부 ID 목록
     * @return 존재하는 첨부 목록
     */
    @Override
    List<Attachment> findAllByIdForUpdate(Iterable<UUID> ids);

    /**
     * 요청된 첨부의 소유 대상만 한 번의 UPDATE로 기록합니다.
     *
     * @param referenceId 기록할 연관 도메인 PK
     * @param attachmentIds 갱신할 첨부 ID 목록
     */
    @Override
    void updateReferenceIdByIds(UUID referenceId, List<UUID> attachmentIds);

    /**
     * 보관 기간이 지나고 아직 어느 대상에도 소유가 기록되지 않은 특정 상태의 첨부를
     * 한 번에 처리할 수 있는 만큼만 조회합니다.
     *
     * 소유가 기록된 첨부는 게시물 삭제와 orphan 정리가 referenceId로 찾을 수 있으므로 제외한다.
     * 임시저장은 확정 없이 소유만 기록해 status를 TMP로 남기기 때문에, status만 보면
     * 편집 중인 임시저장의 첨부까지 만료 대상이 된다.
     *
     * @param status 조회할 첨부 상태
     * @param createdAtBefore 이 시각 이전에 생성된 첨부만 반환
     * @param limit 최대 반환 건수
     * @return 조건에 맞는 첨부 목록
     */
    @Override
    List<Attachment> findAllUnclaimedByStatusAndCreatedAtBefore(
            AttachmentStatus status, Instant createdAtBefore, int limit);

    @Override
    List<Attachment> findAllByObjectKeyInAndStatus(List<String> objectKeys, AttachmentStatus status);

    @Override
    List<Attachment> findAllByReferenceIdAndReferenceType(UUID referenceId, AttachmentReferenceType referenceType);

    @Override
    List<Attachment> findAllByReferenceIdAndReferenceTypeAndIdNotIn(
            UUID referenceId, AttachmentReferenceType referenceType, List<UUID> attachmentIds);

    @Override
    List<Attachment> findAllByReferenceIdInAndReferenceType(
            List<UUID> referenceIds, AttachmentReferenceType referenceType);

    @Override
    void deleteAllByReferenceIdAndReferenceType(UUID referenceId, AttachmentReferenceType referenceType);
}
