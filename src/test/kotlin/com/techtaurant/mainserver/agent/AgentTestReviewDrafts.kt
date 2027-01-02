package com.techtaurant.mainserver.agent

import com.techtaurant.mainserver.agent.entity.ReviewDraft
import com.techtaurant.mainserver.agent.infrastructure.out.ReviewDraftRepository
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import org.assertj.core.api.Assertions.assertThat
import java.util.UUID

fun ReviewDraftRepository.saveTestReviewDraft(
    token: AuthenticatedAgentToken,
    title: String = "검토할 글",
    tags: List<String> = listOf("Kotlin"),
): UUID {
    val id = save(ReviewDraft(token.accountUserId, token.tokenId, title, "검토할 본문", tags))
    assertThat(id).isNotNull()
    return requireNotNull(id)
}
