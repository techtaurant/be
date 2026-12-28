package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.entity.TaggedContent
import com.techtaurant.mainserver.post.entity.normalizeTagName
import com.techtaurant.mainserver.post.entity.validateTagNameLength
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.application.RoomMembershipService
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class TagWriteService(
    private val tagRepository: TagRepository,
    private val roomMembershipService: RoomMembershipService,
) {
    // 크롤링은 이 함수의 예외를 잡고 이어 가므로, 바깥 트랜잭션이 롤백 대상이 되지 않게 @Transactional을 붙이지 않는다.
    fun resolveTags(
        tagNames: Collection<String>,
        publisherId: UUID?,
    ): Set<Tag> {
        val normalizedNames =
            tagNames
                .map(::normalizeTagName)
                .filter(String::isNotEmpty)
                .distinctBy(String::lowercase)

        TaggedContent.validateTagNameCount(normalizedNames)
        normalizedNames.forEach(::validateTagNameLength)

        if (normalizedNames.isEmpty()) {
            return emptySet()
        }

        createMissingTags(normalizedNames)
        val tagsByName = findOldestTagsByLowercaseName(normalizedNames)
        val resolvedTags = normalizedNames.map { tagsByName.getValue(it.lowercase()) }.toSet()

        publisherId?.let { roomMembershipService.joinRoomsWithoutMembers(it, resolvedTags.map { tag -> tag.id!! }) }
        return resolvedTags
    }

    private fun createMissingTags(tagNames: List<String>) {
        val existingNames = findOldestTagsByLowercaseName(tagNames).keys
        // 두 요청이 서로의 태그를 기다리다 멈추지 않도록 이름순으로 넣는다.
        val missingTags = tagNames.filter { it.lowercase() !in existingNames }.sortedBy(String::lowercase).map(::Tag)
        tagRepository.insertIfAbsent(missingTags)
    }

    private fun findOldestTagsByLowercaseName(tagNames: List<String>): Map<String, Tag> =
        tagRepository.findByNameIgnoreCaseIn(tagNames)
            .distinctBy { it.name.lowercase() }
            .associateBy { it.name.lowercase() }
}
