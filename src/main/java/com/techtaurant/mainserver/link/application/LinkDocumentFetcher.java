package com.techtaurant.mainserver.link.application;

import org.jsoup.nodes.Document;

public interface LinkDocumentFetcher {
    Document fetch(String url);
}
