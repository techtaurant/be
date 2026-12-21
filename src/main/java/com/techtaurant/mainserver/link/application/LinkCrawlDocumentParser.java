package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jsoup.HttpStatusException;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

@RequiredArgsConstructor
public class LinkCrawlDocumentParser {
    private static final Pattern ABSOLUTE_DATE_REGEX = Pattern.compile(
            "^\\s*(\\d{4})\\s*(?:[./-]|년)\\s*(\\d{1,2})\\s*(?:[./-]|월)\\s*(\\d{1,2})\\s*(?:일)?\\s*\\.?\\s*$");

    private final LinkDocumentFetcher linkDocumentFetcher;

    public Document fetchPageOrNull(String pageUrl) {
        try {
            return linkDocumentFetcher.fetch(pageUrl);
        } catch (Exception exception) {
            // fetch가 checked 예외인 HttpStatusException을 선언하지 않아 전용 catch 절을 둘 수 없으므로, 타입 검사로 같은 분기를 만든다.
            if (exception instanceof HttpStatusException) {
                return null;
            }
            String message = exception.getMessage();
            throw new ApiException(
                    LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE,
                    exception,
                    message == null ? LinkStatus.LINK_CRAWL_BATCH_NOT_CRAWLABLE.getDescription() : message);
        }
    }

    public String buildPageUrl(String baseUrl, String pageUriTemplate, int page) {
        String pageUri = pageUriTemplate.replace("{page}", String.valueOf(page));
        if (pageUri.startsWith("http://") || pageUri.startsWith("https://")) {
            return pageUri;
        } else {
            return URI.create(baseUrl).resolve(pageUri).toString();
        }
    }

    public String extractArticleUrl(Element item, LinkCrawlBatch batch, String pageUrl) {
        return extractArticleUrl(item, LinkCrawlSelectors.from(batch), pageUrl);
    }

    public String extractArticleUrl(Element item, LinkCrawlSelectors selectors, String pageUrl) {
        Element linkElement = resolveElement(item, selectors.getArticleLinkSelector());
        if (linkElement == null) {
            return null;
        }
        String href = UnicodeWhitespace.trim(linkElement.attr("href"));
        if (UnicodeWhitespace.isBlank(href)) {
            return null;
        }

        String absoluteUrl = linkElement.absUrl("href");
        if (UnicodeWhitespace.isBlank(absoluteUrl)) {
            return URI.create(pageUrl).resolve(href).toString();
        }
        return absoluteUrl;
    }

    public LinkFailedJobDraft extractFailedJobDraft(Element item, LinkCrawlBatch batch, String pageUrl) {
        return extractFailedJobDraft(item, LinkCrawlSelectors.from(batch), pageUrl);
    }

    public LinkFailedJobDraft extractFailedJobDraft(Element item, LinkCrawlSelectors selectors, String pageUrl) {
        String articleUrl = extractArticleUrl(item, selectors, pageUrl);
        if (articleUrl == null) {
            return null;
        }

        return LinkFailedJobDraft.builder().articleUrl(articleUrl).build();
    }

    public LinkSnapshot extractSnapshot(Element item, LinkCrawlBatch batch, String pageUrl) {
        return extractSnapshot(item, LinkCrawlSelectors.from(batch), pageUrl);
    }

    public LinkSnapshot extractSnapshot(Element item, LinkCrawlSelectors selectors, String pageUrl) {
        String absoluteUrl = extractArticleUrl(item, selectors, pageUrl);
        if (absoluteUrl == null) {
            return null;
        }

        String title = resolveText(item, selectors.getTitleSelector());
        if (title == null || UnicodeWhitespace.isBlank(title)) {
            return null;
        }

        String summarySelector = selectors.getSummarySelector();
        String resolvedSummary = summarySelector == null ? null : resolveText(item, summarySelector);
        String summary = resolvedSummary == null ? "" : resolvedSummary;
        Instant createdAt = resolveCreatedAt(item, absoluteUrl, selectors);
        if (createdAt == null) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED);
        }

        return LinkSnapshot.builder()
                .title(title)
                .url(absoluteUrl)
                .summary(summary)
                .createdAt(createdAt)
                .build();
    }

    public LinkSnapshot extractSnapshotFromArticlePage(String articleUrl, LinkCrawlSelectors selectors) {
        Document articleDocument = fetchPageOrNull(articleUrl);
        if (articleDocument == null) {
            return null;
        }
        String title = resolveText(articleDocument, selectors.getTitleSelector());
        if (title == null || UnicodeWhitespace.isBlank(title)) {
            return null;
        }
        String summarySelector = selectors.getSummarySelector();
        String resolvedSummary = summarySelector == null ? null : resolveText(articleDocument, summarySelector);
        String summary = resolvedSummary == null ? "" : resolvedSummary;
        Instant createdAt = parseCreatedAt(firstResolvedValue(articleDocument, selectors.getCreatedAtSelectors()));
        if (createdAt == null) {
            throw new ApiException(LinkStatus.LINK_CRAWL_BATCH_CREATED_AT_REQUIRED);
        }

        return LinkSnapshot.builder()
                .title(title)
                .url(articleUrl)
                .summary(summary)
                .createdAt(createdAt)
                .build();
    }

    public Instant parseCreatedAtFromArticlePage(String articleUrl, String createdAtSelectors) {
        if (createdAtSelectors == null || UnicodeWhitespace.isBlank(createdAtSelectors)) {
            return null;
        }

        Document articleDocument = fetchPageOrNull(articleUrl);
        if (articleDocument == null) {
            return null;
        }
        return parseCreatedAt(firstResolvedValue(articleDocument, createdAtSelectors));
    }

    private Instant resolveCreatedAt(Element item, String articleUrl, LinkCrawlSelectors selectors) {
        Instant createdAtFromListItem = parseCreatedAt(firstResolvedValue(item, selectors.getCreatedAtSelectors()));
        if (createdAtFromListItem != null) {
            return createdAtFromListItem;
        }

        return parseCreatedAtFromArticlePage(articleUrl, selectors.getCreatedAtSelectors());
    }

    private Element resolveElement(Element root, String selector) {
        if (selector == null || UnicodeWhitespace.isBlank(selector)) {
            return null;
        }

        if (UnicodeWhitespace.trim(selector).equals(":self")) {
            return root;
        } else {
            return root.selectFirst(selector);
        }
    }

    private String resolveText(Element root, String selector) {
        Element element = resolveElement(root, selector);
        if (element == null) {
            return null;
        }
        String text = element.text();
        return text == null ? null : UnicodeWhitespace.trim(text);
    }

    private String firstResolvedValue(Element root, String selectors) {
        List<String> resolvedValues = new ArrayList<>();
        for (String selector : toLineList(selectors)) {
            Element element = resolveElement(root, selector);
            if (element == null) {
                continue;
            }
            String datetime = element.attr("datetime");
            String value = datetime == null ? null : UnicodeWhitespace.trim(datetime);
            if (value == null || value.isEmpty()) {
                String content = element.attr("content");
                value = content == null ? null : UnicodeWhitespace.trim(content);
            }
            if (value == null || value.isEmpty()) {
                String text = element.text();
                value = text == null ? null : UnicodeWhitespace.trim(text);
            }
            if (value != null && !value.isEmpty()) {
                resolvedValues.add(value);
            }
        }
        return resolvedValues.isEmpty() ? null : resolvedValues.get(0);
    }

    // 형식마다 파싱을 시도하고, 실패하면 예외를 버린 채 다음 형식으로 넘어간다.
    private Instant parseCreatedAt(String rawValue) {
        if (rawValue == null || UnicodeWhitespace.isBlank(rawValue)) {
            return null;
        }

        try {
            return Instant.parse(rawValue);
        } catch (Throwable exception) {
        }
        try {
            return OffsetDateTime.parse(rawValue).toInstant();
        } catch (Throwable exception) {
        }
        try {
            return ZonedDateTime.parse(rawValue).toInstant();
        } catch (Throwable exception) {
        }
        try {
            return LocalDateTime.parse(rawValue).toInstant(ZoneOffset.UTC);
        } catch (Throwable exception) {
        }
        try {
            return LocalDate.parse(rawValue).atStartOfDay().toInstant(ZoneOffset.UTC);
        } catch (Throwable exception) {
        }
        return parseAbsoluteDate(rawValue);
    }

    private Instant parseAbsoluteDate(String rawValue) {
        Matcher match = ABSOLUTE_DATE_REGEX.matcher(rawValue);
        if (!match.matches()) {
            return null;
        }
        String year = match.group(1);
        String month = match.group(2);
        String day = match.group(3);

        try {
            return LocalDate.of(Integer.parseInt(year), Integer.parseInt(month), Integer.parseInt(day))
                    .atStartOfDay()
                    .toInstant(ZoneOffset.UTC);
        } catch (Throwable exception) {
            return null;
        }
    }

    private List<String> toLineList(String lineSeparatedText) {
        if (lineSeparatedText == null) {
            return Collections.emptyList();
        }
        return lineSeparatedText
                .lines()
                .map(UnicodeWhitespace::trim)
                .filter(line -> !line.isEmpty())
                .toList();
    }
}
