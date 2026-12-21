package com.techtaurant.mainserver.link.application;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitUntilState;
import lombok.SneakyThrows;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

@Component
public class PlaywrightLinkDocumentFetcher implements LinkDocumentFetcher {
    private static final int HTTP_ERROR_STATUS_CODE = 400;
    private static final double NAVIGATION_TIMEOUT_MILLIS = 30_000.0;
    private static final double RENDER_IDLE_TIMEOUT_MILLIS = 5_000.0;

    @Override
    public Document fetch(String url) {
        Playwright playwright = Playwright.create();
        try {
            Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
            try {
                return fetchWithBrowser(browser, url);
            } finally {
                browser.close();
            }
        } finally {
            playwright.close();
        }
    }

    @SneakyThrows(HttpStatusException.class)
    private Document fetchWithBrowser(Browser browser, String url) {
        Page page = browser.newPage();
        try {
            Response response = page.navigate(
                    url,
                    new Page.NavigateOptions().setWaitUntil(WaitUntilState.LOAD).setTimeout(NAVIGATION_TIMEOUT_MILLIS));

            if (response != null && response.status() >= HTTP_ERROR_STATUS_CODE) {
                throw new HttpStatusException("HTTP error fetching URL", response.status(), url);
            }

            waitForRenderedContent(page);
            return Jsoup.parse(page.content(), page.url());
        } finally {
            page.close();
        }
    }

    private void waitForRenderedContent(Page page) {
        try {
            page.waitForLoadState(
                    LoadState.NETWORKIDLE, new Page.WaitForLoadStateOptions().setTimeout(RENDER_IDLE_TIMEOUT_MILLIS));
        } catch (TimeoutError exception) {
            return;
        }
    }
}
