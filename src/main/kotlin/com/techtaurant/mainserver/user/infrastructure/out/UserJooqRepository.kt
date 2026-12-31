package com.techtaurant.mainserver.user.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.common.jooq.containsIgnoreCase
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

@Repository
class UserJooqRepository(
    private val dsl: DSLContext,
) : UserRepository {
    override fun findById(id: UUID): Optional<User> = Optional.ofNullable(dsl.selectFrom(USERS).where(USERS.ID.eq(id)).fetchOne()?.toUser())

    override fun findByIdForUpdate(id: UUID): Optional<User> =
        Optional.ofNullable(dsl.selectFrom(USERS).where(USERS.ID.eq(id)).forNoKeyUpdate().fetchOne()?.toUser())

    // FOR NO KEY UPDATE는 외래 키 검사와 existsByIdForKeyShare의 FOR KEY SHARE를 막지 못한다.
    override fun findByIdForDelete(id: UUID): Optional<User> {
        // 사용자를 지우면 딸린 메시지가 정해지지 않은 순서로 잠겨 서로 추천한 두 회사의 삭제가 교착하므로, 사용자 삭제는 한 번에 하나만 한다.
        dsl.execute("SELECT pg_advisory_xact_lock(hashtext('users.delete'))")
        return Optional.ofNullable(dsl.selectFrom(USERS).where(USERS.ID.eq(id)).forUpdate().fetchOne()?.toUser())
    }

    override fun existsByIdForKeyShare(id: UUID): Boolean =
        dsl.select(USERS.ID).from(USERS).where(USERS.ID.eq(id)).forKeyShare().fetchOne() != null

    override fun findByIdOrHandleInForKeyShare(
        id: UUID,
        handles: Collection<String>,
    ): List<User> =
        dsl.selectFrom(USERS)
            .where(USERS.ID.eq(id).or(USERS.HANDLE.`in`(handles)))
            .orderBy(USERS.ID)
            .forKeyShare()
            .fetch()
            .map { it.toUser() }

    override fun findAllById(ids: Iterable<UUID>): List<User> {
        val userIds = ids.toList()
        if (userIds.isEmpty()) {
            return emptyList()
        }

        return dsl.selectFrom(USERS).where(USERS.ID.`in`(userIds)).fetch().map { it.toUser() }
    }

    override fun findAll(): List<User> = dsl.selectFrom(USERS).fetch().map { it.toUser() }

    override fun existsById(id: UUID): Boolean = dsl.fetchExists(dsl.selectOne().from(USERS).where(USERS.ID.eq(id)))

    override fun count(): Long = dsl.fetchCount(USERS).toLong()

    override fun save(user: User): User {
        val userId = user.id ?: UuidCreator.getTimeOrderedEpoch().also { user.id = it }
        val now = Instant.now()

        if (existsById(userId)) {
            update(user, now)
        } else {
            user.createdAt = now
            user.updatedAt = now
            user.handle =
                dsl.insertInto(USERS)
                    .set(USERS.ID, userId)
                    .set(USERS.NAME, user.name)
                    .set(USERS.EMAIL, user.email)
                    .set(USERS.PROVIDER, user.provider)
                    .set(USERS.IDENTIFIER, user.identifier)
                    .set(USERS.ROLE, user.role)
                    .set(USERS.OPERATOR_USER_ID, user.operatorUserId)
                    .set(USERS.PROFILE_IMAGE_URL, user.profileImageUrl)
                    .set(USERS.SERVICE_PROFILE_IMAGE_ATTACHMENT_ID, user.serviceProfileImageAttachmentId)
                    .set(USERS.CREATED_AT_UTC, now.toUtcOffsetDateTime())
                    .set(USERS.UPDATED_AT_UTC, now.toUtcOffsetDateTime())
                    .set(USERS.BIO, user.bio)
                    .apply { user.handle?.let { set(USERS.HANDLE, it) } }
                    .returning(USERS.HANDLE)
                    .fetchOne(USERS.HANDLE)
        }
        return user
    }

    override fun saveAndFlush(user: User): User = save(user)

    override fun delete(user: User) {
        user.id?.let { dsl.deleteFrom(USERS).where(USERS.ID.eq(it)).execute() }
    }

    override fun deleteAllInBatch() {
        dsl.deleteFrom(USERS).execute()
    }

    override fun findByIdentifierAndProvider(
        identifier: String,
        provider: OAuthProvider,
    ): User? =
        dsl.selectFrom(USERS)
            .where(USERS.IDENTIFIER.eq(identifier).and(USERS.PROVIDER.eq(provider)))
            .fetchOne()
            ?.toUser()

    override fun findByHandleIn(handles: Collection<String>): List<User> {
        if (handles.isEmpty()) {
            return emptyList()
        }
        return dsl.selectFrom(USERS).where(USERS.HANDLE.`in`(handles)).fetch().map { it.toUser() }
    }

    override fun findByNameContainingIgnoreCaseOrderByNameAsc(name: String): List<User> {
        val normalizedName = name.trim()
        val similarity = DSL.function("similarity", Double::class.java, USERS.NAME, DSL.inline(normalizedName))

        return dsl.selectFrom(USERS)
            .where(USERS.NAME.likeIgnoreCase("%$normalizedName%"))
            .orderBy(similarity.desc(), USERS.NAME.asc())
            .fetch()
            .map { record -> record.toUser() }
    }

    // similarity()는 문장부호와 반복된 단어를 구별하지 않아 "kim!"도 "kim"과 1.0이 되므로, 똑같은 사람을 먼저 둔다.
    override fun findAllByNameOrHandleContaining(
        keyword: String,
        limit: Int,
    ): List<User> {
        val normalizedKeyword = keyword.trim().lowercase()
        val isExactMatch = DSL.lower(USERS.NAME).eq(normalizedKeyword).or(USERS.HANDLE.eq(normalizedKeyword))
        val exactMatchOrder = DSL.`when`(isExactMatch, 0).otherwise(1)
        val similarity = DSL.greatest(similarityTo(USERS.NAME, normalizedKeyword), similarityTo(USERS.HANDLE, normalizedKeyword))

        return dsl.selectFrom(USERS)
            .where(containsIgnoreCase(USERS.NAME, normalizedKeyword).or(containsIgnoreCase(USERS.HANDLE, normalizedKeyword)))
            .and(USERS.ROLE.ne(UserRole.AGENT))
            .orderBy(exactMatchOrder.asc(), similarity.desc(), USERS.NAME.asc())
            .limit(limit)
            .fetch()
            .map { record -> record.toUser() }
    }

    override fun findAllByRoleOrderByNameAsc(role: UserRole): List<User> =
        dsl.selectFrom(USERS)
            .where(USERS.ROLE.eq(role))
            .orderBy(USERS.NAME.asc())
            .fetch()
            .map { record -> record.toUser() }

    override fun findAllByOperatorUserIdOrderByCreatedAtAsc(operatorUserId: UUID): List<User> =
        dsl.selectFrom(USERS)
            .where(USERS.OPERATOR_USER_ID.eq(operatorUserId))
            .orderBy(USERS.CREATED_AT_UTC.asc(), USERS.ID.asc())
            .fetch { it.toUser() }

    private fun similarityTo(
        field: Field<String?>,
        keyword: String,
    ): Field<Double> = DSL.function("similarity", Double::class.java, field, DSL.value(keyword))

    private fun update(
        user: User,
        now: Instant,
    ) {
        val userId = requireNotNull(user.id)
        dsl.update(USERS)
            .set(USERS.NAME, user.name)
            .set(USERS.EMAIL, user.email)
            .set(USERS.PROVIDER, user.provider)
            .set(USERS.IDENTIFIER, user.identifier)
            .set(USERS.ROLE, user.role)
            .set(USERS.OPERATOR_USER_ID, user.operatorUserId)
            .set(USERS.PROFILE_IMAGE_URL, user.profileImageUrl)
            .set(USERS.SERVICE_PROFILE_IMAGE_ATTACHMENT_ID, user.serviceProfileImageAttachmentId)
            .set(USERS.UPDATED_AT_UTC, now.toUtcOffsetDateTime())
            .set(USERS.BIO, user.bio)
            .apply { user.handle?.let { set(USERS.HANDLE, it) } }
            .where(USERS.ID.eq(userId))
            .execute()
        user.updatedAt = now
    }

    private fun Instant.toUtcOffsetDateTime(): OffsetDateTime = atOffset(ZoneOffset.UTC)
}
