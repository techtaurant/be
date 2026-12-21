package com.techtaurant.mainserver.common.status;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.config.MessageSourceConfig;
import com.techtaurant.mainserver.post.enums.PostStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

@DisplayName("StatusMessageResolver 테스트")
class StatusMessageResolverTest {
    private final StatusMessageResolver statusMessageResolver =
            new StatusMessageResolver(new MessageSourceConfig().messageSource());

    @ParameterizedTest(name = "Accept-Language={0} → {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "ko-KR | 게시물을 찾을 수 없습니다",
                "en-US | Post not found",
                "zh-CN | 找不到该帖子",
                "zh-TW | 找不到该帖子",
                "ja-JP | 投稿が見つかりません",
                "fr-FR | Post not found",
                "'fr, ja;q=0.8' | 投稿が見つかりません",
            })
    @DisplayName("Accept-Language 헤더의 지원 언어로 메시지를 돌려주고, 지원하지 않는 언어는 영어로 돌려준다")
    void resolve_returnsMessageInRequestedLanguage(String acceptLanguage, String expectedMessage) {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, acceptLanguage);

        // when
        String message = statusMessageResolver.resolve(PostStatus.POST_NOT_FOUND, request);

        // then
        assertThat(message).isEqualTo(expectedMessage);
    }

    @Test
    @DisplayName("Accept-Language 헤더가 없으면 영어 메시지를 돌려준다")
    void resolve_withoutAcceptLanguage_returnsEnglishMessage() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();

        // when
        String message = statusMessageResolver.resolve(PostStatus.POST_NOT_FOUND, request);

        // then
        assertThat(message).isEqualTo("Post not found");
    }
}
