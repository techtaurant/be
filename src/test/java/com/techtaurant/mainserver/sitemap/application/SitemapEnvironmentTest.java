package com.techtaurant.mainserver.sitemap.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.post.dto.PostForSitemap;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.sitemap.infrastructure.out.S3SitemapStorage;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

class SitemapEnvironmentTest {
    @ParameterizedTest
    @ValueSource(strings = {"prod", "dev"})
    @DisplayName("both environments register sitemap components and publish to the configured bucket")
    void both_environments_register_sitemap_components_and_publish_to_the_configured_bucket(String environment) {
        String clientBaseUrl = environment.equals("prod") ? "https://techtaurant.com" : "https://dev.techtaurant.com";
        S3Client s3 = strictMock(S3Client.class);
        PostRepository posts = strictMock(PostRepository.class);
        List<PutObjectRequest> requests = new ArrayList<>();
        UUID postId = UUID.randomUUID();
        doReturn(List.of(PostForSitemap.builder()
                        .id(postId)
                        .updatedAt(Instant.EPOCH)
                        .build()))
                .when(posts)
                .findPostsForSitemap(null, 50_000);
        doAnswer(invocation -> {
                    requests.add(invocation.getArgument(0));
                    Document document;
                    try (InputStream stream = invocation
                            .<RequestBody>getArgument(1)
                            .contentStreamProvider()
                            .newStream()) {
                        document = DocumentBuilderFactory.newInstance()
                                .newDocumentBuilder()
                                .parse(stream);
                    }
                    NodeList locations = document.getElementsByTagName("loc");
                    String key = invocation.<PutObjectRequest>getArgument(0).key();
                    if ("sitemap/posts-1.xml".equals(key)) {
                        assertThat(locations.item(0).getTextContent()).isEqualTo(clientBaseUrl + "/posts/" + postId);
                    } else if ("sitemap/home.xml".equals(key)) {
                        assertThat(locations.item(0).getTextContent()).isEqualTo(clientBaseUrl + "/posts");
                    } else if ("sitemap/index.xml".equals(key)) {
                        assertThat(IntStream.range(0, locations.getLength())
                                        .mapToObj(index -> locations.item(index).getTextContent())
                                        .toList())
                                .containsExactly(
                                        clientBaseUrl + "/sitemap/posts-1.xml", clientBaseUrl + "/sitemap/home.xml");
                    }
                    return PutObjectResponse.builder().build();
                })
                .when(s3)
                .putObject(any(PutObjectRequest.class), any(RequestBody.class));

        new ApplicationContextRunner()
                .withPropertyValues(
                        "app.environment=" + environment,
                        "app.client-base-url=" + clientBaseUrl,
                        "aws.s3.public-bucket-name=techtaurant-public-" + environment)
                .withBean(S3Client.class, () -> s3)
                .withBean(PostRepository.class, () -> posts)
                .withUserConfiguration(
                        SitemapScheduler.class, S3SitemapStorage.class, SitemapService.class, SitemapXmlWriter.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SitemapScheduler.class);
                    context.getBean(SitemapScheduler.class).generate();
                    assertThat(requests.stream().map(PutObjectRequest::bucket).toList())
                            .containsExactly(
                                    "techtaurant-public-" + environment,
                                    "techtaurant-public-" + environment,
                                    "techtaurant-public-" + environment);
                    assertThat(requests.stream().map(PutObjectRequest::key).toList())
                            .containsExactly("sitemap/posts-1.xml", "sitemap/home.xml", "sitemap/index.xml");
                });
    }
}
