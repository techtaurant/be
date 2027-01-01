package com.techtaurant.mainserver.agent

import com.techtaurant.mainserver.user.entity.User
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

fun JdbcTemplate.saveTestAgentToken(
    account: User,
    canRead: Boolean = true,
    canDraft: Boolean = false,
): UUID {
    val id = UUID.randomUUID()
    update(
        """
        INSERT INTO agent_tokens (id, account_user_id, name, token_prefix, token_hash,
            can_read, can_draft, can_reply, can_publish, expires_at_utc, created_at_utc, updated_at_utc)
        VALUES (?, ?, 'test', 'bz_live_abcd', ?, ?, ?, false, false, now() + interval '30 days', now(), now())
        """.trimIndent(),
        id,
        account.id,
        id.toString().replace("-", "").repeat(2),
        canRead,
        canDraft,
    )
    return id
}
