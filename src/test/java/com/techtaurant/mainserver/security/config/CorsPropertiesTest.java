package com.techtaurant.mainserver.security.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.cors.CorsConfiguration;

class CorsPropertiesTest {
    private final CorsConfiguration corsConfiguration = CorsProperties.builder()
            .allowedOriginPatterns("https://techtaurant.com, https://*.techtaurant.com")
            .build()
            .createCorsConfiguration();

    @Test
    @DisplayName("허용 패턴과 일치하는 서브도메인 origin을 반환한다")
    void allow_origin_matching_subdomain_pattern() {
        // given
        String origin = "https://preview.techtaurant.com";

        // when
        String matchedOrigin = corsConfiguration.checkOrigin(origin);

        // then
        assertThat(matchedOrigin).isEqualTo(origin);
    }

    @Test
    @DisplayName("허용 패턴과 일치하지 않는 origin은 거부한다")
    void reject_origin_not_matching_allowed_pattern() {
        // given
        String origin = "https://evil.example";

        // when
        String matchedOrigin = corsConfiguration.checkOrigin(origin);

        // then
        assertThat(matchedOrigin).isNull();
    }

    @Test
    @DisplayName("전체 와일드카드 origin 패턴은 생성 시점에 거부한다")
    void reject_bare_wildcard_origin_pattern() {
        // given
        String bareWildcardPattern = "*";

        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(bareWildcardPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(bareWildcardPattern);
    }

    @Test
    @DisplayName("스킴만 지정한 와일드카드 origin 패턴은 생성 시점에 거부한다")
    void reject_scheme_only_wildcard_origin_pattern() {
        // given
        String schemeOnlyWildcardPattern = "https://techtaurant.com, https://*";

        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(schemeOnlyWildcardPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("https://*");
    }

    @Test
    @DisplayName("포트 패턴이 붙은 host 와일드카드 origin 패턴도 생성 시점에 거부한다")
    void reject_host_wildcard_origin_pattern_with_port_pattern() {
        // given
        String anyPortWildcardPattern = "https://techtaurant.com, https://*:[*]";

        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(anyPortWildcardPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("https://*:[*]");
    }

    @Test
    @DisplayName("포트를 지정해도 host가 와일드카드면 생성 시점에 거부한다")
    void reject_host_wildcard_origin_pattern_with_fixed_port() {
        // given
        String fixedPortWildcardPattern = "https://*:8080";

        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(fixedPortWildcardPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(fixedPortWildcardPattern);
    }

    @Test
    @DisplayName("와일드카드를 반복한 host 패턴도 생성 시점에 거부한다")
    void reject_repeated_wildcard_host_origin_pattern() {
        // given
        String repeatedWildcardPattern = "https://**";

        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(repeatedWildcardPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(repeatedWildcardPattern);
    }

    @Test
    @DisplayName("와일드카드와 구분자만으로 이뤄진 host 패턴도 생성 시점에 거부한다")
    void reject_wildcard_only_host_origin_pattern_with_separator() {
        // given
        String wildcardOnlyPattern = "https://*.*:[*]";

        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(wildcardOnlyPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(wildcardOnlyPattern);
    }

    @Test
    @DisplayName("서브도메인 와일드카드는 포트 패턴이 붙어도 허용한다")
    void allow_subdomain_wildcard_origin_pattern_with_port_pattern() {
        // given
        String subdomainWildcardPattern = "https://*.techtaurant.com:[*]";

        // when
        List<String> patterns = CorsProperties.builder()
                .allowedOriginPatterns(subdomainWildcardPattern)
                .build()
                .getParsedAllowedOriginPatterns();

        // then
        assertThat(patterns).containsExactly(subdomainWildcardPattern);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(
            strings = {
                "https://*.com",
                "https://*.co.uk",
                "https://*.blogspot.com",
            })
    @DisplayName("public suffix 전체를 신뢰하는 서브도메인 wildcard를 거부한다")
    void reject_wildcard_origin_pattern_over_public_suffix(String publicSuffixPattern) {
        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(publicSuffixPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(publicSuffixPattern);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(
            strings = {
                "https://[*]",
                "https://[*]:[*]",
                "https://[*:*]",
                "https://[1*]",
                "https://[::*]",
                "https://*techtaurant.com",
                "https://techtaurant.*",
                "https://techtaurant.com*",
                "https://foo.*",
                "https://user@techtaurant.com",
                "https://techtaurant.com/path",
                "https://techtaurant.com?redirect=evil.example",
                "https://techtaurant.com#fragment",
            })
    @DisplayName("origin이 아닌 문법과 선두 단일 DNS label 외 wildcard를 거부한다")
    void reject_invalid_origin_pattern_grammar(String invalidPattern) {
        // when & then
        assertThatThrownBy(() -> CorsProperties.builder()
                        .allowedOriginPatterns(invalidPattern)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(invalidPattern);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(
            strings = {
                "https://techtaurant.com",
                "http://localhost:3000",
                "https://[2001:db8::1]",
                "https://[2001:db8::1]:8443",
            })
    @DisplayName("wildcard 없는 http와 https origin은 허용한다")
    void allow_exact_http_and_https_origin_patterns(String exactOrigin) {
        // given
        CorsConfiguration configuration = CorsProperties.builder()
                .allowedOriginPatterns(exactOrigin)
                .build()
                .createCorsConfiguration();

        // when
        String matchedOrigin = configuration.checkOrigin(exactOrigin);

        // then
        assertThat(matchedOrigin).isEqualTo(exactOrigin);
    }

    @Test
    @DisplayName("선두 단일 DNS label wildcard는 고정 포트에서도 허용한다")
    void allow_leading_dns_label_wildcard_with_fixed_port() {
        // given
        String pattern = "https://*.techtaurant.com:8443";
        String origin = "https://preview.techtaurant.com:8443";
        CorsConfiguration configuration =
                CorsProperties.builder().allowedOriginPatterns(pattern).build().createCorsConfiguration();

        // when
        String matchedOrigin = configuration.checkOrigin(origin);

        // then
        assertThat(matchedOrigin).isEqualTo(origin);
    }
}
