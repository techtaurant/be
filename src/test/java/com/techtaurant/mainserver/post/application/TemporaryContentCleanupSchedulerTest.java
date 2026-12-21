package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.common.policy.TemporaryContentRetention;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("임시 콘텐츠 정리 배치 단위 테스트")
class TemporaryContentCleanupSchedulerTest {
    /**
     * 배치가 한 번에 지우는 건수와 반복 상한. 스케줄러의 private 상수와 같은 값을 씁니다.
     * 밀린 물량이 회당 상한을 넘을 때 다음 배치를 이어서 도는지가 이 테스트의 관심사입니다.
     */
    private final int draftBatchSize = 100;

    private final int attachmentBatchSize = 500;
    private final int maxBatchesPerRun = 20;

    private final ExpiredDraftCleanupService expiredDraftCleanupService = strictMock(ExpiredDraftCleanupService.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);

    private final TemporaryContentCleanupScheduler scheduler = new TemporaryContentCleanupScheduler(
            expiredDraftCleanupService, attachmentService, new TemporaryContentRetention(14L));

    @Test
    @DisplayName("배치 상한만큼 지워지면 남은 물량을 같은 실행에서 이어서 지운다")
    void deleteExpiredTemporaryContent_backlogExceedsBatchSize_repeatsUntilDrained() {
        // given - 임시저장은 두 배치, 첨부는 세 배치에 걸쳐 있는 물량
        doReturn(draftBatchSize, 30).when(expiredDraftCleanupService).deleteExpiredDrafts(draftBatchSize, null);
        doReturn(attachmentBatchSize, attachmentBatchSize, 7)
                .when(attachmentService)
                .deleteExpiredTmpAttachments(any(), eq(attachmentBatchSize));

        // when
        scheduler.deleteExpiredTemporaryContent();

        // then
        verify(expiredDraftCleanupService, times(2)).deleteExpiredDrafts(draftBatchSize, null);
        verify(attachmentService, times(3)).deleteExpiredTmpAttachments(any(), eq(attachmentBatchSize));
    }

    @Test
    @DisplayName("배치 상한보다 적게 지워지면 그 배치에서 멈춘다")
    void deleteExpiredTemporaryContent_backlogWithinBatchSize_runsSingleBatch() {
        // given
        doReturn(0).when(expiredDraftCleanupService).deleteExpiredDrafts(draftBatchSize, null);
        doReturn(3).when(attachmentService).deleteExpiredTmpAttachments(any(), eq(attachmentBatchSize));

        // when
        scheduler.deleteExpiredTemporaryContent();

        // then
        verify(expiredDraftCleanupService, times(1)).deleteExpiredDrafts(draftBatchSize, null);
        verify(attachmentService, times(1)).deleteExpiredTmpAttachments(any(), eq(attachmentBatchSize));
    }

    @Test
    @DisplayName("물량이 계속 남아 있어도 한 실행의 반복 횟수는 상한을 넘지 않는다")
    void deleteExpiredTemporaryContent_backlogNeverDrains_stopsAtIterationLimit() {
        // given - 매 배치가 상한만큼 지워 잔량이 끝나지 않는 상태
        doReturn(draftBatchSize).when(expiredDraftCleanupService).deleteExpiredDrafts(draftBatchSize, null);
        doReturn(attachmentBatchSize)
                .when(attachmentService)
                .deleteExpiredTmpAttachments(any(), eq(attachmentBatchSize));

        // when
        scheduler.deleteExpiredTemporaryContent();

        // then - 남은 물량은 다음 실행이 이어서 회수한다
        verify(expiredDraftCleanupService, times(maxBatchesPerRun)).deleteExpiredDrafts(draftBatchSize, null);
        verify(attachmentService, times(maxBatchesPerRun)).deleteExpiredTmpAttachments(any(), eq(attachmentBatchSize));
    }
}
