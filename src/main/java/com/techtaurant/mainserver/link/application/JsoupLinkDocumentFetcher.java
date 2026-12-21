package com.techtaurant.mainserver.link.application;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Primary
@Component
public class JsoupLinkDocumentFetcher implements LinkDocumentFetcher {
    private final LinkDocumentFetcher playwrightLinkDocumentFetcher;

    public JsoupLinkDocumentFetcher(
            @Qualifier("playwrightLinkDocumentFetcher") LinkDocumentFetcher playwrightLinkDocumentFetcher) {
        this.playwrightLinkDocumentFetcher = playwrightLinkDocumentFetcher;
    }

    @Override
    public Document fetch(String url) {
        try {
            return Jsoup.connect(url).get();
        } catch (Exception jsoupException) {
            return fetchWithPlaywright(url, jsoupException);
        }
    }

    private Document fetchWithPlaywright(String url, Exception jsoupException) {
        try {
            return playwrightLinkDocumentFetcher.fetch(url);
        } catch (Exception playwrightException) {
            playwrightException.addSuppressed(jsoupException);
            throw playwrightException;
        }
    }
}
