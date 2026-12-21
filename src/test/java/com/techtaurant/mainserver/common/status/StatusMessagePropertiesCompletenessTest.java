package com.techtaurant.mainserver.common.status;

import static com.techtaurant.mainserver.common.status.StatusEnumScanner.scanStatusEnums;
import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("에러 상태 메시지 번역 파일 완전성 테스트")
class StatusMessagePropertiesCompletenessTest {
    private static final int ERROR_HTTP_STATUS_CODE_THRESHOLD = 400;
    private static final int KNOWN_ERROR_STATUS_COUNT = 54;

    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "messages.properties",
                "messages_en.properties",
                "messages_zh.properties",
                "messages_ja.properties"
            })
    @DisplayName("모든 에러 상태 코드는 언어별 메시지 파일마다 비어 있지 않은 번역을 가진다")
    void everyErrorStatus_hasTranslationInEachMessageFile(String messageFileName)
            throws ClassNotFoundException, IOException {
        // given
        List<StatusIfs> errorStatuses = new ArrayList<>();
        for (Class<? extends StatusIfs> statusEnum : scanStatusEnums()) {
            for (StatusIfs status : statusEnum.getEnumConstants()) {
                if (status.getHttpStatusCode() >= ERROR_HTTP_STATUS_CODE_THRESHOLD) {
                    errorStatuses.add(status);
                }
            }
        }
        Properties messages = loadMessageFile(messageFileName);

        // when
        List<String> untranslatedStatusCodes = errorStatuses.stream()
                .map(StatusMessageResolver::messageKeyOf)
                .filter(messageKey -> {
                    String message = messages.getProperty(messageKey);
                    return message == null || UnicodeWhitespace.isBlank(message);
                })
                .toList();

        // then
        assertThat(errorStatuses)
                .describedAs("에러 상태를 스캔하지 못하면 번역 누락 검사가 무의미해진다")
                .hasSizeGreaterThanOrEqualTo(KNOWN_ERROR_STATUS_COUNT);
        assertThat(untranslatedStatusCodes)
                .describedAs(messageFileName + " 에 번역이 없으면 해당 언어 사용자에게 다른 언어 메시지가 나간다")
                .isEmpty();
    }

    private Properties loadMessageFile(String messageFileName) throws IOException {
        InputStream messageStream = getClass().getClassLoader().getResourceAsStream(messageFileName);
        if (messageStream == null) {
            throw new IllegalArgumentException(messageFileName + " 이 없습니다");
        }
        try (Reader reader = new InputStreamReader(messageStream, StandardCharsets.UTF_8)) {
            Properties messages = new Properties();
            messages.load(reader);
            return messages;
        }
    }
}
