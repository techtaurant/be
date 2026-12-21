package com.techtaurant.mainserver.notification.infrastructure.in;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import io.restassured.RestAssured;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("알림 Swagger 문서")
class NotificationControllerSwaggerIntegrationTest extends IntegrationTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("안읽은 알림 수 조회 성공 응답은 unreadCount 스키마를 노출한다")
    void getMyUnreadNotificationCount_successResponse_exposesUnreadCountSchema() throws Exception {
        JsonNode openApi = getOpenApiDocs();

        JsonNode successResponse = openApi.path("paths")
                .path("/api/notifications/unread-count")
                .path("get")
                .path("responses")
                .path("200");

        JsonNode responseSchema = resolveSuccessResponseSchema(openApi, successResponse);

        JsonNode properties = responseSchema.path("properties");
        String schemaDebug = responseSchema.toPrettyString();
        JsonNode dataSchema = resolveSchema(openApi, properties.path("data"));
        JsonNode dataProperties = dataSchema.path("properties");

        assertTrue(properties.has("status"), "성공 응답 스키마에 status 필드가 있어야 한다: " + schemaDebug);
        assertTrue(properties.has("data"), "성공 응답 스키마에 data 필드가 있어야 한다: " + schemaDebug);
        assertTrue(properties.has("message"), "성공 응답 스키마에 message 필드가 있어야 한다: " + schemaDebug);
        assertTrue(
                dataProperties.has("unreadCount"), "data 스키마에 unreadCount 필드가 있어야 한다: " + dataSchema.toPrettyString());
    }

    @Test
    @DisplayName("알림 스키마는 썸네일 필드를 노출하고 읽음 처리 전용 wrapper DTO를 만들지 않는다")
    void notificationSchemas_exposeThumbnailUrlWithoutReadApiWrapper() throws Exception {
        JsonNode openApi = getOpenApiDocs();

        JsonNode components = openApi.path("components").path("schemas");
        JsonNode itemSchema = components.path("NotificationListItemResponse");
        JsonNode itemProperties = itemSchema.path("properties");

        assertTrue(itemProperties.has("id"), "알림 항목 스키마에 id 필드가 있어야 한다: " + itemSchema.toPrettyString());
        assertTrue(
                itemProperties.has("thumbnailUrl"),
                "알림 항목 스키마에 thumbnailUrl 필드가 있어야 한다: " + itemSchema.toPrettyString());
        // Kotlin은 thumbnailUrl 프로퍼티 타입이 nullable이 아닌지 리플렉션으로 확인했다.
        // Java에서는 같은 사실을 builder에 null을 넣으면 thumbnailUrl의 non-null 검사가 실패하는지로 확인한다.
        NullPointerException thumbnailUrlNullException = assertThrows(
                NullPointerException.class,
                () -> NotificationListItemResponse.builder()
                        .id(UUID.randomUUID())
                        .type(NotificationType.FOLLOW)
                        .payloadHtml("")
                        .thumbnailUrl(null)
                        .isRead(false)
                        .createdAt(Instant.EPOCH)
                        .arguments(List.of())
                        .build(),
                "알림 썸네일 URL은 기본 이미지 fallback이 있으므로 nullable이면 안 된다.");
        assertEquals(
                "thumbnailUrl is marked non-null but is null",
                thumbnailUrlNullException.getMessage(),
                "알림 썸네일 URL은 기본 이미지 fallback이 있으므로 nullable이면 안 된다.");
        assertFalse(
                itemProperties.path("thumbnailUrl").path("nullable").asBoolean(false),
                "알림 썸네일 URL OpenAPI 스키마는 nullable이면 안 된다: "
                        + itemProperties.path("thumbnailUrl").toPrettyString());
        assertTrue(itemProperties.has("arguments"), "알림 항목 스키마에 arguments 필드가 있어야 한다: " + itemSchema.toPrettyString());
        assertFalse(
                components.has("MarkNotificationsReadApiResponse"),
                "읽음 처리 성공 응답은 별도 wrapper DTO 스키마를 노출하지 않아야 한다: " + fieldNameList(components));
    }

    private JsonNode getOpenApiDocs() throws JsonProcessingException {
        return objectMapper.readTree(RestAssured.given()
                .when()
                .get("/v3/api-docs")
                .then()
                .statusCode(200)
                .extract()
                .asString());
    }

    private JsonNode resolveSchema(JsonNode openApi, JsonNode schema) {
        JsonNode ref = schema.path("$ref");
        if (!ref.isMissingNode() && !ref.isNull()) {
            String refText = ref.asText();
            String schemaName = refText.substring(refText.lastIndexOf('/') + 1);
            return openApi.path("components").path("schemas").path(schemaName);
        }

        return schema;
    }

    private JsonNode resolveSuccessResponseSchema(JsonNode openApi, JsonNode successResponse) {
        JsonNode content = successResponse.path("content");
        JsonNode mediaTypeNode;
        if (content.has("application/json")) {
            mediaTypeNode = content.path("application/json");
        } else if (content.has("*/*")) {
            mediaTypeNode = content.path("*/*");
        } else {
            Iterator<JsonNode> mediaTypeNodes = content.elements();
            mediaTypeNode = mediaTypeNodes.hasNext() ? mediaTypeNodes.next() : content.path("application/json");
        }

        return resolveSchema(openApi, mediaTypeNode.path("schema"));
    }

    // Kotlin의 fieldNames().asSequence().toList()와 같은 순서의 이름 목록을 만든다.
    private static List<String> fieldNameList(JsonNode node) {
        List<String> fieldNames = new ArrayList<>();
        node.fieldNames().forEachRemaining(fieldNames::add);
        return fieldNames;
    }
}
