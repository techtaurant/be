package com.techtaurant.mainserver.message.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.jooq.keys.MESSAGES__MESSAGES_LINK_ID_FKEY
import com.techtaurant.mainserver.jooq.tables.MessageLikeLog.Companion.MESSAGE_LIKE_LOG
import com.techtaurant.mainserver.jooq.tables.MessageReposts.Companion.MESSAGE_REPOSTS
import com.techtaurant.mainserver.jooq.tables.MessageRooms.Companion.MESSAGE_ROOMS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.records.MessagesRecord
import com.techtaurant.mainserver.link.enums.LinkStatus
import com.techtaurant.mainserver.message.application.MessageLocation
import com.techtaurant.mainserver.message.application.MessageReplyNode
import com.techtaurant.mainserver.message.dto.MessageRoomResponse
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.dto.UserReplyPosition
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import org.jooq.CommonTableExpression
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

private const val MAX_ANCESTOR_REPLIES = 20

@Repository
class MessageJooqRepository(
    private val dsl: DSLContext,
) : MessageRepository {
    @Transactional
    override fun saveRootMessage(
        message: Message,
        tagIds: List<UUID>,
    ): Message {
        val messageId = message.id ?: UuidCreator.getTimeOrderedEpoch().also { message.id = it }
        insertMessage(messageId, message)
        insertMessageRooms(messageId, tagIds, message.createdAt)
        return message
    }

    override fun saveReply(message: Message): Message {
        val messageId = message.id ?: UuidCreator.getTimeOrderedEpoch().also { message.id = it }
        insertMessage(messageId, message)
        return message
    }

    override fun incrementRootReplyCount(rootMessageId: UUID): Message? =
        dsl.update(MESSAGES)
            .set(MESSAGES.REPLY_COUNT, MESSAGES.REPLY_COUNT.plus(1L))
            .where(MESSAGES.ID.eq(rootMessageId))
            .and(MESSAGES.DELETED_AT_UTC.isNull)
            .returning()
            .fetchOne()
            ?.toMessage()

    override fun incrementAncestorReplyCounts(
        parentMessageId: UUID,
        rootMessageId: UUID,
    ) {
        val ancestors = DSL.table(DSL.name("ancestors"))
        val ancestorId = DSL.field(DSL.name("ancestors", "id"), MESSAGES.ID.dataType)
        val ancestorParentId = DSL.field(DSL.name("ancestors", "parent_message_id"), MESSAGES.PARENT_MESSAGE_ID.dataType)
        val ancestorsQuery =
            DSL.name("ancestors").fields("id", "parent_message_id").`as`(
                DSL.select(MESSAGES.ID, MESSAGES.PARENT_MESSAGE_ID)
                    .from(MESSAGES)
                    .where(MESSAGES.ID.eq(parentMessageId))
                    .unionAll(
                        DSL.select(MESSAGES.ID, MESSAGES.PARENT_MESSAGE_ID)
                            .from(MESSAGES)
                            .join(ancestors).on(MESSAGES.ID.eq(ancestorParentId)),
                    ),
            )

        dsl.withRecursive(ancestorsQuery)
            .update(MESSAGES)
            .set(MESSAGES.REPLY_COUNT, MESSAGES.REPLY_COUNT.plus(1L))
            .where(MESSAGES.ID.`in`(DSL.select(ancestorId).from(ancestors)))
            .and(MESSAGES.ID.ne(rootMessageId))
            .execute()
    }

    override fun addLikeCount(
        id: UUID,
        difference: Long,
    ) {
        dsl.update(MESSAGES)
            .set(MESSAGES.LIKE_COUNT, MESSAGES.LIKE_COUNT.plus(difference))
            .where(MESSAGES.ID.eq(id))
            .execute()
    }

    override fun addRepostCount(
        id: UUID,
        difference: Long,
    ) {
        dsl.update(MESSAGES)
            .set(MESSAGES.REPOST_COUNT, MESSAGES.REPOST_COUNT.plus(difference))
            .where(MESSAGES.ID.eq(id))
            .execute()
    }

    override fun incrementViewCount(id: UUID) = incrementViewCount(MESSAGES.ID.eq(id))

    override fun incrementRepresentativeViewCount(postId: UUID) =
        incrementViewCount(MESSAGES.POST_ID.eq(postId).and(MESSAGES.KIND.eq(MessageKind.POST)))

    override fun findById(id: UUID): Message? = dsl.selectFrom(MESSAGES).where(MESSAGES.ID.eq(id)).fetchOne()?.toMessage()

    override fun findByIdForUpdate(id: UUID): Message? =
        dsl.selectFrom(MESSAGES).where(MESSAGES.ID.eq(id)).forUpdate().fetchOne()?.toMessage()

    // 답글을 쓰는 요청이 맨 위 메시지부터 잠그므로, 누르거나 리포스트하지 않은 맨 위 메시지까지 먼저 잠가야 서로 기다리지 않는다.
    override fun lockWrittenLikedOrRepostedMessages(userId: UUID) {
        val rootMessageId = DSL.coalesce(MESSAGES.ROOT_MESSAGE_ID, MESSAGES.ID)
        val likedMessageIds = DSL.select(MESSAGE_LIKE_LOG.MESSAGE_ID).from(MESSAGE_LIKE_LOG).where(MESSAGE_LIKE_LOG.USER_ID.eq(userId))
        val likedRootMessageIds = DSL.select(rootMessageId).from(MESSAGES).where(MESSAGES.ID.`in`(likedMessageIds))
        val repostedMessageIds = DSL.select(MESSAGE_REPOSTS.MESSAGE_ID).from(MESSAGE_REPOSTS).where(MESSAGE_REPOSTS.USER_ID.eq(userId))
        val writtenRootMessageIds = DSL.select(rootMessageId).from(MESSAGES).where(MESSAGES.AUTHOR_ID.eq(userId))
        val isMessageToLock =
            MESSAGES.ID.`in`(likedMessageIds)
                .or(MESSAGES.ID.`in`(likedRootMessageIds))
                .or(MESSAGES.ID.`in`(repostedMessageIds))
                .or(MESSAGES.AUTHOR_ID.eq(userId))
                .or(MESSAGES.ID.`in`(writtenRootMessageIds))
        // 글 삭제가 글, 메시지 순서로 잠그므로 메시지가 가리키는 글을 먼저 잠근다.
        dsl.select(POSTS.ID)
            .from(POSTS)
            .where(POSTS.ID.`in`(DSL.select(MESSAGES.POST_ID).from(MESSAGES).where(isMessageToLock)))
            .orderBy(POSTS.ID)
            .forKeyShare()
            .execute()
        dsl.select(MESSAGES.ID)
            .from(MESSAGES)
            .where(isMessageToLock)
            .orderBy(MESSAGES.ROOT_MESSAGE_ID.isNotNull, MESSAGES.ID)
            .forUpdate()
            .execute()
    }

    override fun deleteAllByAuthorId(authorId: UUID) {
        dsl.deleteFrom(MESSAGES).where(MESSAGES.AUTHOR_ID.eq(authorId)).execute()
    }

    override fun countConversationsByLinkIds(linkIds: Collection<UUID>): Map<UUID, Long> {
        val rootId = DSL.coalesce(MESSAGES.ROOT_MESSAGE_ID, MESSAGES.ID).`as`("root_id")
        val mentioned =
            dsl.selectDistinct(MESSAGES.LINK_ID, rootId)
                .from(MESSAGES)
                .where(MESSAGES.LINK_ID.`in`(linkIds))
                .and(MESSAGES.DELETED_AT_UTC.isNull)
                .asTable("mentioned")
        val linkId = requireNotNull(mentioned.field(MESSAGES.LINK_ID))
        val root = MESSAGES.`as`("root")
        return dsl.select(linkId, DSL.sum(root.REPLY_COUNT.plus(1L)))
            .from(mentioned)
            .join(root).on(root.ID.eq(mentioned.field(rootId)))
            .where(MessageConditions.visibleRootMessage(null, root))
            .groupBy(linkId)
            .fetch().associate { it.value1()!! to it.value2()!!.longValueExact() }
    }

    override fun findByIds(ids: Collection<UUID>): List<Message> {
        if (ids.isEmpty()) {
            return emptyList()
        }
        return dsl.selectFrom(MESSAGES).where(MESSAGES.ID.`in`(ids)).fetch().map { it.toMessage() }
    }

    override fun findUserMessageIds(
        userId: UUID,
        viewerId: UUID?,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition> {
        // 묶어 두지 않으면 PostgreSQL이 차단 조건을 지날 행을 1개로 어림해, 그 사람의 메시지를 모두 읽고 정렬한다.
        val isVisible = DSL.exists(DSL.selectOne().where(MessageConditions.visibleRootMessage(viewerId)).offset(0))
        return dsl.select(MESSAGES.ID, MESSAGES.CREATED_AT_UTC)
            .from(MESSAGES)
            .where(MESSAGES.AUTHOR_ID.eq(userId))
            .and(MESSAGES.KIND.`in`(MessageKind.MESSAGE, MessageKind.LINE, MessageKind.LINK))
            .and(cursor?.let { isOlderThan(it) } ?: DSL.noCondition())
            .and(isVisible)
            .orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc())
            .limit(limit)
            .fetch { MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()) }
    }

    override fun findUserReplyIds(
        userId: UUID,
        viewerId: UUID?,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<UserReplyPosition> {
        val rootMessages = MESSAGES.`as`("root_messages")
        // 묶어 두지 않으면 PostgreSQL이 보이는 조건을 지날 행을 1개로 어림해, 그 사람의 답글을 모두 읽고 정렬한다.
        val isVisible =
            DSL.exists(
                DSL.selectOne()
                    .from(rootMessages)
                    .where(rootMessages.ID.eq(MESSAGES.ROOT_MESSAGE_ID))
                    .and(MessageConditions.visibleReply(viewerId))
                    .and(MessageConditions.visibleRootMessage(viewerId, rootMessages))
                    .offset(0),
            )
        return dsl.select(MESSAGES.ID, MESSAGES.CREATED_AT_UTC, MESSAGES.ROOT_MESSAGE_ID)
            .from(MESSAGES)
            .where(MESSAGES.AUTHOR_ID.eq(userId))
            .and(MESSAGES.KIND.eq(MessageKind.REPLY))
            .and(cursor?.let { isOlderThan(it) } ?: DSL.noCondition())
            .and(isVisible)
            .orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc())
            .limit(limit)
            .fetch { UserReplyPosition(MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()), it.value3()!!) }
    }

    override fun findAncestorReplyIds(replyIds: List<UUID>): Map<UUID, List<UUID>> {
        if (replyIds.isEmpty()) {
            return emptyMap()
        }
        val replies = MESSAGES.`as`("replies")
        val parents = MESSAGES.`as`("parents")
        val ancestors = DSL.table(DSL.name("ancestor_replies"))
        val replyId = DSL.field(DSL.name("ancestor_replies", "reply_id"), MESSAGES.ID.dataType)
        val ancestorId = DSL.field(DSL.name("ancestor_replies", "ancestor_id"), MESSAGES.ID.dataType)
        val ancestorParentId = DSL.field(DSL.name("ancestor_replies", "parent_message_id"), MESSAGES.PARENT_MESSAGE_ID.dataType)
        val distance = DSL.field(DSL.name("ancestor_replies", "distance"), Int::class.java)
        val ancestorsQuery =
            DSL.name("ancestor_replies").fields("reply_id", "ancestor_id", "parent_message_id", "distance").`as`(
                DSL.select(replies.ID, parents.ID, parents.PARENT_MESSAGE_ID, DSL.inline(1))
                    .from(replies)
                    .join(parents).on(parents.ID.eq(replies.PARENT_MESSAGE_ID))
                    .where(replies.ID.`in`(replyIds))
                    .and(parents.KIND.eq(MessageKind.REPLY))
                    .unionAll(
                        DSL.select(replyId, parents.ID, parents.PARENT_MESSAGE_ID, distance.plus(1))
                            .from(ancestors)
                            .join(parents).on(parents.ID.eq(ancestorParentId))
                            .where(parents.KIND.eq(MessageKind.REPLY))
                            .and(distance.lt(MAX_ANCESTOR_REPLIES)),
                    ),
            )

        return dsl.withRecursive(ancestorsQuery)
            .select(replyId, ancestorId)
            .from(ancestors)
            .orderBy(replyId, distance.desc())
            .fetch()
            .groupBy({ it.value1()!! }, { it.value2()!! })
    }

    override fun findWithAncestorsById(id: UUID): List<Message> {
        val lineage = DSL.name("lineage")
        val lineageId = DSL.field(lineage.append(MESSAGES.ID.unqualifiedName), MESSAGES.ID.dataType)
        val lineageParentId = DSL.field(lineage.append(MESSAGES.PARENT_MESSAGE_ID.unqualifiedName), MESSAGES.PARENT_MESSAGE_ID.dataType)
        val lineageQuery =
            lineage.`as`(
                dsl.select(MESSAGES.ID, MESSAGES.PARENT_MESSAGE_ID)
                    .from(MESSAGES)
                    .where(MESSAGES.ID.eq(id))
                    .unionAll(
                        dsl.select(MESSAGES.ID, MESSAGES.PARENT_MESSAGE_ID)
                            .from(MESSAGES)
                            .join(DSL.table(lineage)).on(MESSAGES.ID.eq(lineageParentId)),
                    ),
            )
        return dsl.withRecursive(lineageQuery)
            .selectFrom(MESSAGES)
            .where(MESSAGES.ID.`in`(DSL.select(lineageId).from(lineageQuery)))
            .fetch()
            .map { it.toMessage() }
    }

    override fun findLocationById(id: UUID): MessageLocation? {
        val rootMessages = MESSAGES.`as`("root_messages")
        val replies = MESSAGES.`as`("replies")
        val roomIds =
            DSL.array(
                DSL.select(MESSAGE_ROOMS.TAG_ID)
                    .from(MESSAGE_ROOMS)
                    .where(MESSAGE_ROOMS.MESSAGE_ID.eq(rootMessages.ID))
                    .orderBy(MESSAGE_ROOMS.POSITION),
            )
        val replyLinkIds =
            DSL.array(
                DSL.selectDistinct(replies.LINK_ID)
                    .from(replies)
                    .where(replies.ROOT_MESSAGE_ID.eq(rootMessages.ID))
                    .and(replies.LINK_ID.isNotNull),
            )
        return dsl.select(
            MESSAGES.KIND,
            rootMessages.ID,
            rootMessages.POST_ID,
            rootMessages.LINK_ID,
            roomIds,
            replyLinkIds,
            MESSAGES.AUTHOR_ID,
        )
            .from(MESSAGES)
            .join(rootMessages).on(rootMessages.ID.eq(DSL.coalesce(MESSAGES.ROOT_MESSAGE_ID, MESSAGES.ID)))
            .where(MESSAGES.ID.eq(id))
            .fetchOne {
                MessageLocation(
                    rootMessageId = it.value2()!!,
                    kind = it.value1()!!,
                    authorId = it.value7()!!,
                    roomIds = it.value5().filterNotNull(),
                    postId = it.value3(),
                    linkIds = (it.value6().toList() + it.value4()).filterNotNull().toSet(),
                )
            }
    }

    override fun findReplyNodes(rootMessageIds: Collection<UUID>): List<MessageReplyNode> =
        dsl.select(MESSAGES.ID, MESSAGES.PARENT_MESSAGE_ID, MESSAGES.CREATED_AT_UTC, MESSAGES.DELETED_AT_UTC)
            .from(MESSAGES)
            .where(MESSAGES.ROOT_MESSAGE_ID.`in`(rootMessageIds))
            .fetch()
            .map { MessageReplyNode(it.value1()!!, it.value2()!!, it.value3()!!.toInstant(), it.value4()?.toInstant()) }

    override fun findFirstReplyAuthorIds(
        rootMessageIds: Collection<UUID>,
        viewerId: UUID?,
        limit: Int,
    ): Map<UUID, List<UUID>> {
        val hiddenReplies = hiddenRepliesQuery(rootMessageIds)
        val hiddenReplyId = DSL.field("unnest({0})", MESSAGES.ID.dataType, hiddenReplies.field("ids"))
        val authorOrder =
            DSL.rowNumber()
                .over(DSL.partitionBy(MESSAGES.ROOT_MESSAGE_ID).orderBy(DSL.min(MESSAGES.CREATED_AT_UTC), MESSAGES.AUTHOR_ID))
                .`as`("author_order")
        val replyAuthors =
            dsl.select(MESSAGES.ROOT_MESSAGE_ID, MESSAGES.AUTHOR_ID, authorOrder)
                .from(MESSAGES)
                .where(MESSAGES.ROOT_MESSAGE_ID.`in`(rootMessageIds))
                .and(MessageConditions.visibleReply(viewerId))
                .and(MESSAGES.ID.notIn(DSL.select(hiddenReplyId).from(hiddenReplies)))
                .groupBy(MESSAGES.ROOT_MESSAGE_ID, MESSAGES.AUTHOR_ID)
                .asTable("reply_authors")
        val rootMessageId = replyAuthors.field(MESSAGES.ROOT_MESSAGE_ID)!!
        val authorId = replyAuthors.field(MESSAGES.AUTHOR_ID)!!
        return dsl.withRecursive(hiddenReplies)
            .select(rootMessageId, authorId)
            .from(replyAuthors)
            .where(replyAuthors.field(authorOrder)!!.le(limit))
            .orderBy(rootMessageId, replyAuthors.field(authorOrder))
            .fetch()
            .groupBy({ it.value1()!! }, { it.value2()!! })
    }

    override fun findPostedAt(
        messageId: UUID,
        roomId: UUID,
    ): Instant? =
        dsl.select(MESSAGE_ROOMS.CREATED_AT_UTC)
            .from(MESSAGE_ROOMS)
            .where(MESSAGE_ROOMS.MESSAGE_ID.eq(messageId))
            .and(MESSAGE_ROOMS.TAG_ID.eq(roomId))
            .fetchOne(MESSAGE_ROOMS.CREATED_AT_UTC)
            ?.toInstant()

    override fun findRoomsByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageRoomResponse>> {
        if (messageIds.isEmpty()) {
            return emptyMap()
        }
        return dsl.select(MESSAGE_ROOMS.MESSAGE_ID, TAGS.ID, TAGS.NAME)
            .from(MESSAGE_ROOMS)
            .join(TAGS).on(TAGS.ID.eq(MESSAGE_ROOMS.TAG_ID))
            .where(MESSAGE_ROOMS.MESSAGE_ID.`in`(messageIds))
            .orderBy(MESSAGE_ROOMS.MESSAGE_ID, MESSAGE_ROOMS.POSITION)
            .fetch()
            .groupBy({ it.value1()!! }, { MessageRoomResponse(id = it.value2()!!, name = it.value3()!!) })
    }

    private fun isOlderThan(cursor: MessageTimelineCursor): Condition =
        DSL.row(MESSAGES.CREATED_AT_UTC, MESSAGES.ID).lt(cursor.createdAt.atOffset(ZoneOffset.UTC), cursor.messageId)

    /** 지운 답글과 그 아래 답글의 id를 한 단에 한 행씩 모은다. 답글마다 한 행이면 PostgreSQL이 행 수를 크게 어림해 훨씬 느린 계획을 고른다. */
    private fun hiddenRepliesQuery(rootMessageIds: Collection<UUID>): CommonTableExpression<*> {
        val hiddenReplies = DSL.name("hidden_replies")
        val parentIds = DSL.field(hiddenReplies.append("ids"), MESSAGES.ID.dataType.array())

        fun replyIds(condition: Condition) =
            DSL.array(dsl.select(MESSAGES.ID).from(MESSAGES).where(MESSAGES.ROOT_MESSAGE_ID.`in`(rootMessageIds)).and(condition))

        return hiddenReplies.fields("ids").`as`(
            dsl.select(replyIds(MESSAGES.DELETED_AT_UTC.isNotNull))
                .unionAll(
                    dsl.select(replyIds(MESSAGES.PARENT_MESSAGE_ID.eq(DSL.any(parentIds)).and(MESSAGES.DELETED_AT_UTC.isNull)))
                        .from(DSL.table(hiddenReplies))
                        .where(DSL.cardinality(parentIds).gt(0)),
                ),
        )
    }

    private fun incrementViewCount(condition: Condition) {
        dsl.update(MESSAGES)
            .set(MESSAGES.VIEW_COUNT, MESSAGES.VIEW_COUNT.plus(1L))
            .where(condition)
            .and(MESSAGES.DELETED_AT_UTC.isNull)
            .execute()
    }

    private fun insertMessage(
        messageId: UUID,
        message: Message,
    ) {
        try {
            dsl.insertInto(MESSAGES)
                .set(MESSAGES.ID, messageId)
                .set(MESSAGES.KIND, message.kind)
                .set(MESSAGES.AUTHOR_ID, message.authorId)
                .set(MESSAGES.PARENT_MESSAGE_ID, message.parentMessageId)
                .set(MESSAGES.ROOT_MESSAGE_ID, message.rootMessageId)
                .set(MESSAGES.POST_ID, message.postId)
                .set(MESSAGES.LINK_ID, message.linkId)
                .set(MESSAGES.CONTENT, message.content)
                .set(MESSAGES.CONTINUED_CONTENTS, message.continuedContents.toTypedArray<String?>())
                .set(MESSAGES.SEARCH_TEXT, message.searchText)
                .set(MESSAGES.LIKE_COUNT, message.likeCount)
                .set(MESSAGES.REPLY_COUNT, message.replyCount)
                .set(MESSAGES.REPOST_COUNT, message.repostCount)
                .set(MESSAGES.VIEW_COUNT, message.viewCount)
                .set(MESSAGES.DELETED_AT_UTC, message.deletedAt?.atOffset(ZoneOffset.UTC))
                .set(MESSAGES.CREATED_AT_UTC, message.createdAt.atOffset(ZoneOffset.UTC))
                .set(MESSAGES.UPDATED_AT_UTC, message.updatedAt.atOffset(ZoneOffset.UTC))
                .execute()
        } catch (exception: DataIntegrityViolationException) {
            val cause = exception.mostSpecificCause as? PSQLException ?: throw exception
            val error = cause.serverErrorMessage ?: throw exception
            if (cause.sqlState == PSQLState.FOREIGN_KEY_VIOLATION.state &&
                error.table == MESSAGES.name &&
                error.constraint == MESSAGES__MESSAGES_LINK_ID_FKEY.name
            ) {
                throw ApiException(LinkStatus.LINK_NOT_FOUND)
            }
            throw exception
        }
    }

    private fun insertMessageRooms(
        messageId: UUID,
        tagIds: List<UUID>,
        createdAt: Instant,
    ) {
        if (tagIds.isEmpty()) {
            return
        }
        val createdAtUtc = createdAt.atOffset(ZoneOffset.UTC)
        dsl.insertInto(
            MESSAGE_ROOMS,
            MESSAGE_ROOMS.MESSAGE_ID,
            MESSAGE_ROOMS.TAG_ID,
            MESSAGE_ROOMS.POSITION,
            MESSAGE_ROOMS.CREATED_AT_UTC,
        )
            .valuesOfRows(tagIds.mapIndexed { position, tagId -> DSL.row(messageId, tagId, position.toShort(), createdAtUtc) })
            .execute()
    }

    private fun MessagesRecord.toMessage(): Message =
        Message(
            kind = requireNotNull(kind),
            authorId = requireNotNull(authorId),
            content = requireNotNull(content),
            continuedContents = requireNotNull(continuedContents).filterNotNull(),
            parentMessageId = parentMessageId,
            rootMessageId = rootMessageId,
            postId = postId,
            linkId = linkId,
            searchText = requireNotNull(searchText),
            likeCount = requireNotNull(likeCount),
            replyCount = requireNotNull(replyCount),
            repostCount = requireNotNull(repostCount),
            viewCount = requireNotNull(viewCount),
            deletedAt = deletedAtUtc?.toInstant(),
            createdAt = requireNotNull(createdAtUtc).toInstant(),
        ).also {
            it.id = id
            it.updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }
}
