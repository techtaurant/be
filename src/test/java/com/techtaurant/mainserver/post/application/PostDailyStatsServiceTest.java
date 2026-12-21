package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.post.infrastructure.out.PostDailyStatsRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class PostDailyStatsServiceTest {
    private final PostDailyStatsRepository postDailyStatsRepository = strictMock(PostDailyStatsRepository.class);

    private final PostDailyStatsService postDailyStatsService = new PostDailyStatsService(postDailyStatsRepository);

    private final UUID postId = UUID.randomUUID();
    private final LocalDate statDate = LocalDate.now(ZoneOffset.UTC);

    @Test
    @DisplayName("해당 일자 레코드가 있으면 증분 쿼리만 실행한다")
    void incrementViewCount_withExistingDailyStats_runsChangeQueryOnly() {
        // given
        doReturn(1).when(postDailyStatsRepository).incrementViewCount(postId, statDate);

        // when
        postDailyStatsService.incrementViewCount(postId, statDate);

        // then
        verify(postDailyStatsRepository, times(1)).incrementViewCount(postId, statDate);
        verify(postDailyStatsRepository, never()).insertIfAbsent(any(), any(), any());
    }

    @Test
    @DisplayName("해당 일자 레코드가 없으면 insertIfAbsent로 생성한 뒤 증분을 재시도한다")
    void incrementViewCount_withoutDailyStats_insertsThenRetriesChange() {
        // given
        doReturn(0, 1).when(postDailyStatsRepository).incrementViewCount(postId, statDate);
        doReturn(1).when(postDailyStatsRepository).insertIfAbsent(any(), eq(postId), eq(statDate));

        // when
        postDailyStatsService.incrementViewCount(postId, statDate);

        // then
        // 예외 기반 재시도는 23505로 트랜잭션을 중단시키므로, 충돌을 DB에서 무시하는 경로만 사용해야 한다
        InOrder inOrder = inOrder(postDailyStatsRepository);
        inOrder.verify(postDailyStatsRepository, calls(1)).incrementViewCount(postId, statDate);
        inOrder.verify(postDailyStatsRepository, calls(1)).insertIfAbsent(any(), eq(postId), eq(statDate));
        inOrder.verify(postDailyStatsRepository, calls(1)).incrementViewCount(postId, statDate);
    }

    @Test
    @DisplayName("동시 생성으로 insertIfAbsent가 아무 행도 넣지 못해도 증분을 재시도한다")
    void incrementCommentCount_whenInsertSkippedByConcurrentCreate_stillRetriesChange() {
        // given
        doReturn(0, 1).when(postDailyStatsRepository).incrementCommentCount(postId, statDate);
        doReturn(0).when(postDailyStatsRepository).insertIfAbsent(any(), eq(postId), eq(statDate));

        // when
        postDailyStatsService.incrementCommentCount(postId, statDate);

        // then
        verify(postDailyStatsRepository, times(2)).incrementCommentCount(postId, statDate);
    }
}
