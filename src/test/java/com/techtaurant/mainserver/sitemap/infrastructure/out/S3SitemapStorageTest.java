package com.techtaurant.mainserver.sitemap.infrastructure.out;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

class S3SitemapStorageTest {
    private final S3Client s3 = strictMock(S3Client.class);
    private final S3SitemapStorage storage = new S3SitemapStorage(s3, "isolated-test-bucket");

    @Test
    @DisplayName("uploads XML to the configured public bucket")
    void uploads_XML_to_the_configured_public_bucket() throws Exception {
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        doReturn(PutObjectResponse.builder().build()).when(s3).putObject(request.capture(), body.capture());
        storage.publishXml("sitemap/index.xml", "<sitemapindex/>".getBytes(StandardCharsets.UTF_8));
        assertThat(request.getValue().bucket()).isEqualTo("isolated-test-bucket");
        assertThat(request.getValue().key()).isEqualTo("sitemap/index.xml");
        assertThat(request.getValue().contentType()).isEqualTo("application/xml; charset=utf-8");
        assertThat(request.getValue().cacheControl()).isEqualTo("no-store");
        byte[] uploadedXml;
        try (InputStream stream = body.getValue().contentStreamProvider().newStream()) {
            uploadedXml = stream.readAllBytes();
        }
        assertThat(uploadedXml).isEqualTo("<sitemapindex/>".getBytes(StandardCharsets.UTF_8));
    }
}
