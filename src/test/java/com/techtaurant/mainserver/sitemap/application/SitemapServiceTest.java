package com.techtaurant.mainserver.sitemap.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.post.dto.PostForSitemap;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.sitemap.infrastructure.out.SitemapStorage;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

class SitemapServiceTest {
    private final PostRepository posts = strictMock(PostRepository.class);
    private final SitemapStorage storage = mock(SitemapStorage.class);
    private final SitemapService service =
            new SitemapService(posts, new SitemapXmlWriter("https://techtaurant.com"), storage);

    @Test
    @DisplayName("publishes a short page without another query")
    void publishes_a_short_page_without_another_query() {
        List<PostForSitemap> page = IntStream.range(0, 1_001)
                .mapToObj(index -> PostForSitemap.builder()
                        .id(new UUID(0, (long) index + 1))
                        .updatedAt(Instant.EPOCH)
                        .build())
                .toList();
        doReturn(page).when(posts).findPostsForSitemap(null, 50_000);
        doAnswer(invocation -> {
                    Document document = DocumentBuilderFactory.newInstance()
                            .newDocumentBuilder()
                            .parse(new ByteArrayInputStream(invocation.<byte[]>getArgument(1)));
                    assertThat(document.getElementsByTagName("url").getLength()).isEqualTo(1_001);
                    assertThat(document.getElementsByTagName("loc").item(1_000).getTextContent())
                            .endsWith(page.get(page.size() - 1).getId().toString());
                    return null;
                })
                .when(storage)
                .publishXml(eq("sitemap/posts-1.xml"), any());

        service.generate();

        InOrder inOrder = inOrder(posts, storage);
        inOrder.verify(posts, calls(1)).findPostsForSitemap(null, 50_000);
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/posts-1.xml"), any());
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/home.xml"), any());
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/index.xml"), any());
        verify(posts, times(1)).findPostsForSitemap(any(), anyInt());
    }

    @Test
    @DisplayName("uploads each completed XML before reading the next file and publishes the index last")
    void uploads_each_completed_XML_before_reading_the_next_file_and_publishes_the_index_last() {
        stubPosts(50_001);
        List<Integer> counts = new ArrayList<>();
        doAnswer(invocation -> {
                    Document document = DocumentBuilderFactory.newInstance()
                            .newDocumentBuilder()
                            .parse(new ByteArrayInputStream(invocation.<byte[]>getArgument(1)));
                    counts.add(document.getElementsByTagName("url").getLength());
                    return null;
                })
                .when(storage)
                .publishXml(argThat(key -> key.startsWith("sitemap/posts-")), any());
        doAnswer(invocation -> {
                    Document document = DocumentBuilderFactory.newInstance()
                            .newDocumentBuilder()
                            .parse(new ByteArrayInputStream(invocation.<byte[]>getArgument(1)));
                    NodeList locations = document.getElementsByTagName("loc");
                    assertThat(IntStream.range(0, locations.getLength())
                                    .mapToObj(index -> locations.item(index).getTextContent())
                                    .toList())
                            .containsExactly(
                                    "https://techtaurant.com/sitemap/posts-1.xml",
                                    "https://techtaurant.com/sitemap/posts-2.xml",
                                    "https://techtaurant.com/sitemap/home.xml");
                    return null;
                })
                .when(storage)
                .publishXml(eq("sitemap/index.xml"), any());

        service.generate();

        InOrder inOrder = inOrder(storage, posts);
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/posts-1.xml"), any());
        inOrder.verify(posts, calls(1)).findPostsForSitemap(new UUID(0, 50_000), 50_000);
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/posts-2.xml"), any());
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/home.xml"), any());
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/index.xml"), any());
        assertThat(counts).containsExactly(50_000, 1);
    }

    @Test
    @DisplayName("second file upload failure leaves the index unchanged")
    void second_file_upload_failure_leaves_the_index_unchanged() {
        stubPosts(50_001);
        doThrow(new IllegalStateException("S3 unavailable")).when(storage).publishXml(eq("sitemap/posts-2.xml"), any());

        assertThatThrownBy(() -> service.generate()).isInstanceOf(IllegalStateException.class);

        verify(storage, times(1)).publishXml(eq("sitemap/posts-1.xml"), any());
        verify(storage, never()).publishXml(eq("sitemap/home.xml"), any());
        verify(storage, never()).publishXml(eq("sitemap/index.xml"), any());
    }

    @Test
    @DisplayName("home upload failure leaves the index unchanged")
    void home_upload_failure_leaves_the_index_unchanged() {
        doReturn(Collections.emptyList()).when(posts).findPostsForSitemap(null, 50_000);
        doThrow(new IllegalStateException("S3 unavailable")).when(storage).publishXml(eq("sitemap/home.xml"), any());

        assertThatThrownBy(() -> service.generate()).isInstanceOf(IllegalStateException.class);

        verify(storage, never()).publishXml(eq("sitemap/index.xml"), any());
    }

    @Test
    @DisplayName("next page failure preserves the completed file and leaves the index unchanged")
    void next_page_failure_preserves_the_completed_file_and_leaves_the_index_unchanged() {
        List<PostForSitemap> chunk = IntStream.range(0, 50_000)
                .mapToObj(index -> PostForSitemap.builder()
                        .id(new UUID(0, (long) index))
                        .updatedAt(Instant.EPOCH)
                        .build())
                .toList();
        doReturn(chunk).when(posts).findPostsForSitemap(null, 50_000);
        doThrow(new IllegalStateException("DB unavailable"))
                .when(posts)
                .findPostsForSitemap(chunk.get(chunk.size() - 1).getId(), 50_000);

        assertThatThrownBy(() -> service.generate()).isInstanceOf(IllegalStateException.class);

        verify(storage, times(1)).publishXml(eq("sitemap/posts-1.xml"), any());
        verify(storage, never()).publishXml(eq("sitemap/posts-2.xml"), any());
        verify(storage, never()).publishXml(eq("sitemap/index.xml"), any());
    }

    @Test
    @DisplayName("empty published set publishes only home and index")
    void empty_published_set_publishes_only_home_and_index() {
        doReturn(Collections.emptyList()).when(posts).findPostsForSitemap(null, 50_000);
        doAnswer(invocation -> {
                    Document document = DocumentBuilderFactory.newInstance()
                            .newDocumentBuilder()
                            .parse(new ByteArrayInputStream(invocation.<byte[]>getArgument(1)));
                    NodeList locations = document.getElementsByTagName("loc");
                    assertThat(locations.getLength()).isEqualTo(1);
                    assertThat(locations.item(0).getTextContent())
                            .isEqualTo("https://techtaurant.com/sitemap/home.xml");
                    return null;
                })
                .when(storage)
                .publishXml(eq("sitemap/index.xml"), any());

        service.generate();

        InOrder inOrder = inOrder(storage);
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/home.xml"), any());
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/index.xml"), any());
        verify(storage, never()).publishXml(argThat(key -> key.startsWith("sitemap/posts-")), any());
    }

    @Test
    @DisplayName("exactly 50000 posts checks the next cursor without publishing an extra file")
    void exactly_50000_posts_checks_the_next_cursor_without_publishing_an_extra_file() {
        stubPosts(50_000);

        service.generate();

        InOrder inOrder = inOrder(posts, storage);
        inOrder.verify(posts, calls(1)).findPostsForSitemap(null, 50_000);
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/posts-1.xml"), any());
        inOrder.verify(posts, calls(1)).findPostsForSitemap(new UUID(0, 50_000), 50_000);
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/home.xml"), any());
        inOrder.verify(storage, calls(1)).publishXml(eq("sitemap/index.xml"), any());
        verify(posts, times(2)).findPostsForSitemap(any(), anyInt());
        verify(storage, never()).publishXml(eq("sitemap/posts-2.xml"), any());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "50000, 1", "50001, 2", "100000, 2", "100001, 3"})
    @DisplayName("splits pages without dropping posts or creating an extra empty file")
    void splits_pages_without_dropping_posts_or_creating_an_extra_empty_file(long total, int expectedFiles) {
        stubPosts(total);
        AtomicLong uploadedPosts = new AtomicLong(0L);
        AtomicInteger uploadedFiles = new AtomicInteger(0);
        doAnswer(invocation -> {
                    byte[] bytes = invocation.getArgument(1);
                    Document document = DocumentBuilderFactory.newInstance()
                            .newDocumentBuilder()
                            .parse(new ByteArrayInputStream(bytes));
                    NodeList locations = document.getElementsByTagName("loc");
                    assertThat(locations.getLength()).isBetween(1, 50_000);
                    for (int index = 0; index < locations.getLength(); index++) {
                        assertThat(locations.item(index).getTextContent())
                                .isEqualTo("https://techtaurant.com/posts/"
                                        + new UUID(0, uploadedPosts.get() + index + 1));
                    }
                    uploadedPosts.addAndGet(locations.getLength());
                    uploadedFiles.incrementAndGet();
                    assertThat(invocation.<String>getArgument(0))
                            .isEqualTo("sitemap/posts-" + uploadedFiles.get() + ".xml");
                    assertThat(bytes.length).isLessThan(SitemapXmlWriter.MAX_BYTES);
                    return null;
                })
                .when(storage)
                .publishXml(argThat(key -> key.startsWith("sitemap/posts-")), any());

        service.generate();

        assertThat(uploadedPosts.get()).isEqualTo(total);
        assertThat(uploadedFiles.get()).isEqualTo(expectedFiles);
    }

    private void stubPosts(long total) {
        doAnswer(invocation -> {
                    UUID afterId = invocation.getArgument(0);
                    long after = afterId == null ? 0 : afterId.getLeastSignificantBits();
                    return LongStream.rangeClosed(after + 1, Math.min(after + 50_000, total))
                            .mapToObj(leastSignificantBits -> PostForSitemap.builder()
                                    .id(new UUID(0, leastSignificantBits))
                                    .updatedAt(Instant.EPOCH)
                                    .build())
                            .toList();
                })
                .when(posts)
                .findPostsForSitemap(any(), eq(50_000));
    }
}
