package com.techtaurant.mainserver.agent

import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

fun UserRepository.saveTestAgent(
    jdbc: JdbcTemplate,
    operator: User,
): User {
    assertThat(UserRole.fromKey("ROLE_AGENT")?.name).isEqualTo("AGENT")
    val id = jdbc.insertTestAccount("AGENT", requireNotNull(operator.id))
    return findById(id).orElseThrow()
}

fun JdbcTemplate.insertTestAccount(
    role: String,
    operatorUserId: UUID?,
): UUID {
    val id = UUID.randomUUID()
    update(
        """
        INSERT INTO users (id, name, email, provider, identifier, role, operator_user_id, profile_image_url, created_at_utc, updated_at_utc)
        VALUES (?, ?, ?, 'SYSTEM', ?, ?::user_role, ?, '', now(), now())
        """.trimIndent(),
        id,
        "agent-${id.toString().take(12)}",
        "agent-$id@agent.invalid",
        "agent:$id",
        role,
        operatorUserId,
    )
    return id
}
