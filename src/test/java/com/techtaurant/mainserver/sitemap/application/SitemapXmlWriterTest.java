package com.techtaurant.mainserver.sitemap.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.post.dto.PostForSitemap;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

class SitemapXmlWriterTest {
    private final SitemapXmlWriter writer = new SitemapXmlWriter("https://techtaurant.com");

    @Test
    @DisplayName("renders canonical URLs and actual update timestamps as valid namespaced XML")
    void renders_canonical_URLs_and_actual_update_timestamps_as_valid_namespaced_XML() throws Exception {
        PostForSitemap post = PostForSitemap.builder()
                .id(UUID.randomUUID())
                .updatedAt(Instant.parse("2026-10-20T12:34:56Z"))
                .build();
        byte[] xml = writer.writePostsXml(List.of(post));
        DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
        documentBuilderFactory.setNamespaceAware(true);
        Document document = documentBuilderFactory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        assertThat(document.getDocumentElement().getNamespaceURI())
                .isEqualTo("http://www.sitemaps.org/schemas/sitemap/0.9");
        assertThat(document.getElementsByTagName("loc").item(0).getTextContent())
                .isEqualTo("https://techtaurant.com/posts/" + post.getId());
        assertThat(document.getElementsByTagName("lastmod").item(0).getTextContent())
                .isEqualTo(post.getUpdatedAt().toString());
    }

    @Test
    @DisplayName("index uses the supplied paths in order regardless of sitemap type")
    void index_uses_the_supplied_paths_in_order_regardless_of_sitemap_type() throws Exception {
        List<String> paths = List.of("sitemap/home.xml", "sitemap/posts-1.xml", "sitemap/users-1.xml");
        DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
        documentBuilderFactory.setNamespaceAware(true);
        Document document = documentBuilderFactory
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(writer.writeIndexXml(paths)));
        assertThat(document.getDocumentElement().getLocalName()).isEqualTo("sitemapindex");
        assertThat(document.getDocumentElement().getNamespaceURI())
                .isEqualTo("http://www.sitemaps.org/schemas/sitemap/0.9");
        assertThat(document.getElementsByTagName("sitemap").getLength()).isEqualTo(3);
        assertThat(document.getElementsByTagName("loc").item(0).getTextContent())
                .isEqualTo("https://techtaurant.com/sitemap/home.xml");
        assertThat(document.getElementsByTagName("loc").item(1).getTextContent())
                .isEqualTo("https://techtaurant.com/sitemap/posts-1.xml");
        assertThat(document.getElementsByTagName("loc").item(2).getTextContent())
                .isEqualTo("https://techtaurant.com/sitemap/users-1.xml");
        assertThat(document.getElementsByTagName("lastmod").getLength()).isZero();
    }

    @Test
    @DisplayName("home contains only the canonical listing URL without invented modification time")
    void home_contains_only_the_canonical_listing_URL_without_invented_modification_time() throws Exception {
        DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
        documentBuilderFactory.setNamespaceAware(true);
        Document document =
                documentBuilderFactory.newDocumentBuilder().parse(new ByteArrayInputStream(writer.writeHomeXml()));
        assertThat(document.getDocumentElement().getLocalName()).isEqualTo("urlset");
        assertThat(document.getDocumentElement().getNamespaceURI())
                .isEqualTo("http://www.sitemaps.org/schemas/sitemap/0.9");
        assertThat(document.getElementsByTagName("url").getLength()).isEqualTo(1);
        assertThat(document.getElementsByTagName("loc").item(0).getTextContent())
                .isEqualTo("https://techtaurant.com/posts");
        assertThat(document.getElementsByTagName("lastmod").getLength()).isZero();
    }

    @Test
    @DisplayName("accepts an empty published set")
    void accepts_an_empty_published_set() {
        assertThat(new String(writer.writePostsXml(Collections.emptyList()), StandardCharsets.UTF_8))
                .contains("urlset")
                .doesNotContain("<url>");
    }
}
