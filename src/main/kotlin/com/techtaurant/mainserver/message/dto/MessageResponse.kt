package com.techtaurant.mainserver.message.dto

import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.link.dto.LinkSummaryResponse
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "메시지 정보")
data class MessageResponse(
    @field:Schema(description = "메시지 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(
        description = "메시지 종류. MESSAGE 보통 메시지, POST 글의 대표 메시지, LINE 줄 댓글, LINK 링크 공유, REPLY 답글",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val kind: MessageKind,
    @field:Schema(description = "작성자", requiredMode = Schema.RequiredMode.REQUIRED)
    val author: UserSummaryResponse,
    @field:Schema(description = "고른 순서의 방 목록. 답글은 맨 위 메시지의 방입니다", requiredMode = Schema.RequiredMode.REQUIRED)
    val rooms: List<MessageRoomResponse>,
    @field:Schema(description = "일반 글자 본문", requiredMode = Schema.RequiredMode.REQUIRED)
    val content: String,
    @field:Schema(description = "같은 사람이 이어 쓴 문단", requiredMode = Schema.RequiredMode.REQUIRED)
    val continuedContents: List<String>,
    @field:Schema(
        description = "본문과 이어 쓴 문단에서 언급된 사용자. 있는 아이디만 담고, 없으면 빈 배열입니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val mentions: List<MessageMentionResponse> = emptyList(),
    @field:Schema(description = "추천 수", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    val likeCount: Long,
    @field:Schema(
        description = "보는 사람이 누른 추천 상태. 누르지 않았거나 로그인하지 않았으면 NONE입니다",
        example = "NONE",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val likeStatus: LikeStatus = LikeStatus.NONE,
    @field:Schema(description = "답글 수", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    val replyCount: Long,
    @field:Schema(description = "리포스트 수", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    val repostCount: Long,
    @field:Schema(
        description = "보는 사람이 리포스트했는지. 로그인하지 않았거나 답글이면 false입니다",
        example = "false",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val isReposted: Boolean = false,
    @field:Schema(
        description = "답글이 달린 부모 메시지 ID. 맨 위 메시지는 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val parentMessageId: UUID?,
    @field:Schema(
        description = "대화의 맨 위 메시지 ID. 맨 위 메시지는 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val rootMessageId: UUID?,
    @field:Schema(
        description = "부모 답글을 쓴 사람. 부모가 답글일 때만 있고, 맨 위 메시지와 거기에 바로 단 답글, 차단한 사람의 답글에 단 답글은 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val parentAuthor: UserSummaryResponse? = null,
    @field:Schema(
        description = "내가 차단한 사람의 답글인지. true이면 쓴 사람과 내용이 가려집니다",
        example = "false",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val isBanned: Boolean = false,
    @field:Schema(
        description = "메시지가 속한 글의 요약. 종류가 POST나 LINE일 때만 있고, 나머지는 null입니다",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
        nullable = true,
    )
    val post: MessagePostSummaryResponse? = null,
    @field:Schema(description = "첨부한 링크의 요약. 링크가 없거나 차단한 사람의 답글이면 null입니다", nullable = true)
    val link: LinkSummaryResponse? = null,
    @field:Schema(description = "작성 시각", example = "2026-12-25T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
    val createdAt: Instant,
)
