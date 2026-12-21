package com.techtaurant.mainserver.sitemap.application;

import com.techtaurant.mainserver.post.dto.PostForSitemap;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import lombok.SneakyThrows;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 사이트맵 XML을 직렬화합니다.
 */
@Component
public class SitemapXmlWriter {
    public static final int MAX_URLS = 50_000;
    public static final int MAX_BYTES = 50 * 1024 * 1024;

    private final String clientBaseUrl;

    public SitemapXmlWriter(@Value("${app.client-base-url}") String clientBaseUrl) {
        this.clientBaseUrl = clientBaseUrl;
    }

    /**
     * 전달받은 사이트맵 파일 경로를 가리키는 인덱스를 생성합니다.
     * FE rewrite를 통해 접근할 공개 주소를 사용하며, 선택 항목인 인덱스 lastmod는 생략합니다.
     */
    public byte[] writeIndexXml(List<String> sitemapPaths) {
        StringBuilder indexXml = new StringBuilder();
        indexXml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>").append('\n');
        indexXml.append("<sitemapindex xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">")
                .append('\n');
        for (String path : sitemapPaths) {
            indexXml.append("    <sitemap><loc>" + clientBaseUrl + "/" + path + "</loc></sitemap>")
                    .append('\n');
        }
        indexXml.append("</sitemapindex>").append('\n');
        return indexXml.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 목록의 대표 URL만 포함합니다. 실제 갱신 시각을 추적하지 않으므로 lastmod는 생략합니다. */
    public byte[] writeHomeXml() {
        StringBuilder homeXml = new StringBuilder();
        homeXml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>").append('\n');
        homeXml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">")
                .append('\n');
        homeXml.append("    <url><loc>" + clientBaseUrl + "/posts</loc></url>").append('\n');
        homeXml.append("</urlset>").append('\n');
        return homeXml.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 조회한 게시글 한 페이지를 XML 바이트로 변환합니다. 파일 분할은 호출자가 담당합니다. */
    @SneakyThrows(XMLStreamException.class)
    public byte[] writePostsXml(List<PostForSitemap> posts) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        XMLStreamWriter xml = XMLOutputFactory.newFactory().createXMLStreamWriter(output, "UTF-8");
        try {
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement("urlset");
            xml.writeDefaultNamespace("http://www.sitemaps.org/schemas/sitemap/0.9");
            for (PostForSitemap post : posts) {
                xml.writeStartElement("url");
                xml.writeStartElement("loc");
                xml.writeCharacters(clientBaseUrl + "/posts/" + post.getId());
                xml.writeEndElement();
                xml.writeStartElement("lastmod");
                xml.writeCharacters(post.getUpdatedAt().toString());
                xml.writeEndElement();
                xml.writeEndElement();
            }
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.flush();
        } finally {
            xml.close();
        }
        if (output.size() > MAX_BYTES) {
            throw new IllegalArgumentException("Sitemap exceeds 50 MiB; split before publishing");
        }
        return output.toByteArray();
    }
}
