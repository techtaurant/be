package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.link.enums.LinkStatus
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.enums.MessageStatus
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class MessageContentValidator(
    private val linkRepository: LinkRepository,
) {
    fun validate(
        content: String,
        linkId: UUID?,
    ) {
        if (content.isBlank() && linkId == null) throw ApiException(MessageStatus.MESSAGE_CONTENT_REQUIRED)
        if (linkId != null && !linkRepository.existsById(linkId)) throw ApiException(LinkStatus.LINK_NOT_FOUND)
    }
}
