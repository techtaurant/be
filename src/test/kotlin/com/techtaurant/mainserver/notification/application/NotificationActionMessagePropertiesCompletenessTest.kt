package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.enums.NotificationType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.Properties

@DisplayName("알림 행의 문구 번역 파일 완전성 테스트")
class NotificationActionMessagePropertiesCompletenessTest {
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["messages.properties", "messages_en.properties", "messages_zh.properties", "messages_ja.properties"])
    @DisplayName("모든 알림 종류는 언어별 메시지 파일마다 비어 있지 않은 문구를 가진다")
    fun everyNotificationType_hasActionTextInEachMessageFile(messageFileName: String) {
        // Given
        val koreanActionKeys = actionKeysOf(loadMessageFile("messages.properties"))

        // When
        val actionKeys = actionKeysOf(loadMessageFile(messageFileName))

        // Then
        val untranslatedTypes = NotificationType.entries.filter { type -> actionKeys.none { isActionKeyOf(type, it) } }
        assertThat(untranslatedTypes)
            .describedAs("$messageFileName 에 문구가 없으면 그 종류의 알림이 다른 언어로 보이거나 목록 조회가 실패한다")
            .isEmpty()
        assertThat(actionKeys)
            .describedAs("한 종류의 문구가 여럿이면 $messageFileName 에도 모두 있어야 한다")
            .isEqualTo(koreanActionKeys)
    }

    private fun isActionKeyOf(
        type: NotificationType,
        messageKey: String,
    ): Boolean {
        val typeActionKey = ACTION_KEY_PREFIX + type.name.lowercase().replace('_', '-')
        return messageKey == typeActionKey || messageKey.startsWith("$typeActionKey.")
    }

    private fun actionKeysOf(messages: Properties): Set<String> =
        messages
            .stringPropertyNames()
            .filter { it.startsWith(ACTION_KEY_PREFIX) && messages.getProperty(it).isNotBlank() }
            .toSet()

    private fun loadMessageFile(messageFileName: String): Properties {
        val messageStream = requireNotNull(javaClass.classLoader.getResourceAsStream(messageFileName)) { "$messageFileName 이 없습니다" }
        return messageStream.reader(Charsets.UTF_8).use { reader -> Properties().apply { load(reader) } }
    }

    companion object {
        private const val ACTION_KEY_PREFIX = "notification.action."
    }
}
