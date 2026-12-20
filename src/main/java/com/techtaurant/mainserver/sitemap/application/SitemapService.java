package com.techtaurant.mainserver.sitemap.application;

import com.techtaurant.mainserver.post.dto.PostForSitemap;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.sitemap.infrastructure.out.SitemapStorage;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SitemapService {
    private static final Logger log = LoggerFactory.getLogger(SitemapService.class);

    private final PostRepository postRepository;
    private final SitemapXmlWriter sitemapXmlWriter;
    private final SitemapStorage sitemapStorage;

    public void generate() {
        List<String> sitemapPaths = new ArrayList<>();
        long totalUrls = 0L;

        // 게시글 sitemap xml 생성
        int postFileCount = 0;
        UUID postAfterId = null;
        List<PostForSitemap> posts;
        do {
            posts = postRepository.findPostsForSitemap(postAfterId, SitemapXmlWriter.MAX_URLS);
            if (posts.isEmpty()) {
                break;
            }
            String path = "sitemap/posts-" + (++postFileCount) + ".xml";

            sitemapStorage.publishXml(path, sitemapXmlWriter.writePostsXml(posts));

            sitemapPaths.add(path);
            totalUrls += posts.size();
            postAfterId = posts.get(posts.size() - 1).getId();
        } while (posts.size() == SitemapXmlWriter.MAX_URLS);

        // 홈 화면 sitemap xml 생성
        String homePath = "sitemap/home.xml";
        sitemapStorage.publishXml(homePath, sitemapXmlWriter.writeHomeXml());
        sitemapPaths.add(homePath);

        // sitemap index xml 생성
        sitemapStorage.publishXml("sitemap/index.xml", sitemapXmlWriter.writeIndexXml(sitemapPaths));

        log.info("Published sitemap: urls={}, postFiles={}", totalUrls, postFileCount);
    }
}
