package com.techtaurant.mainserver.message.application

import org.springframework.stereotype.Component

@Component
class MentionedHandleParser {
    fun parse(text: String): List<String> =
        URL_OR_MENTION_PATTERN.findAll(text)
            .mapNotNull { it.groups[HANDLE_GROUP]?.value?.lowercase() }
            .distinct()
            .toList()

    private companion object {
        const val HANDLE_GROUP = 1

        // 화면이 본문에서 주소와 아이디를 찾는 규칙과 같아야 한다. 주소도 함께 찾아야 주소 안의 @를 건너뛴다.
        // 자바의 \s에는 전각 공백이 없어 \p{Z}를 더하고, RegexOption.IGNORE_CASE는 영문이 아닌 글자까지 같게 보아 (?i)를 쓴다.
        val URL_OR_MENTION_PATTERN = Regex("""(?i)https?://[^\s\p{Z}]*[^\s\p{Z}.,!?)\]]|@([a-z0-9._-]*[a-z0-9_-])""")
    }
}
