package com.techtaurant.mainserver.link.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JsoupLinkDocumentFetcher 테스트")
class JsoupLinkDocumentFetcherTest {
    private final LinkDocumentFetcher playwrightLinkDocumentFetcher = strictMock(LinkDocumentFetcher.class);
    private final JsoupLinkDocumentFetcher fetcher = new JsoupLinkDocumentFetcher(playwrightLinkDocumentFetcher);

    @Test
    @DisplayName("Jsoup 요청이 실패하면 Playwright로 렌더링 문서를 가져온다")
    void fetchFallsBackToPlaywrightWhenJsoupFails() {
        // Given
        String url = "not-a-url";
        Document fallbackDocument = Jsoup.parse(
                """
                <html>
                  <body>
                    <main>CSR 렌더링</main>
                  </body>
                </html>""",
                url);
        doReturn(fallbackDocument).when(playwrightLinkDocumentFetcher).fetch(url);

        // When
        Document result = fetcher.fetch(url);

        // Then
        Element mainElement = result.selectFirst("main");
        String mainText = mainElement == null ? null : mainElement.text();
        assertThat(mainText).isEqualTo("CSR 렌더링");
        verify(playwrightLinkDocumentFetcher, times(1)).fetch(url);
    }

    @Test
    @DisplayName("Playwright fallback도 실패하면 Jsoup 실패 원인을 suppressed exception으로 보존한다")
    void fetchPreservesJsoupFailureWhenPlaywrightFails() {
        // Given
        String url = "not-a-url";
        IllegalStateException playwrightException = new IllegalStateException("playwright failure");
        doThrow(playwrightException).when(playwrightLinkDocumentFetcher).fetch(url);

        // When
        IllegalStateException result = assertThrows(IllegalStateException.class, () -> fetcher.fetch(url));

        // Then
        assertThat(result).isSameAs(playwrightException);
        assertThat(result.getSuppressed()).hasSize(1).allSatisfy(suppressedException -> assertThat(suppressedException)
                .isInstanceOf(IllegalArgumentException.class));
    }
}
