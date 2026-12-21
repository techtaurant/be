package com.techtaurant.mainserver.common.swagger;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.common.dto.ValidationErrorResponse;
import com.techtaurant.mainserver.common.status.StatusIfs;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MapSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

class ApiErrorCodeOperationCustomizerTest {
    private final ApiErrorCodeOperationCustomizer customizer = new ApiErrorCodeOperationCustomizer();
    private final TestController controller = new TestController();

    @Test
    @DisplayName("400 에러 응답에는 비즈니스 에러와 검증 에러 스키마를 함께 설정한다")
    void customize_withBadRequestAnnotation_addsComposedSchemaAndValidationExample() throws NoSuchMethodException {
        // Given
        Operation operation = new Operation();
        HandlerMethod handlerMethod = createHandlerMethod("badRequest");

        // When
        Operation customized = customizer.customize(operation, handlerMethod);

        // Then
        ApiResponse response = requireNotNull(customized.getResponses().get("400"));
        assertThat(response.getDescription()).isEqualTo("입력값 검증 실패 또는 비즈니스 규칙 위반");

        MediaType mediaType = requireNotNull(response.getContent().get("application/json"));
        assertThat(mediaType.getExamples()).containsKeys("잘못된 요청", "중복 요청", "Validation 에러");

        Example businessErrorExample = requireNotNull(mediaType.getExamples().get("잘못된 요청"));
        Map<String, Object> expectedBusinessErrorExampleValue = new LinkedHashMap<>();
        expectedBusinessErrorExampleValue.put("status", 1400);
        expectedBusinessErrorExampleValue.put("data", null);
        expectedBusinessErrorExampleValue.put("message", "잘못된 요청");
        assertThat(businessErrorExample.getValue()).isEqualTo(expectedBusinessErrorExampleValue);

        Example validationExample = requireNotNull(mediaType.getExamples().get("Validation 에러"));
        Map<String, Object> expectedValidationExampleValue = new LinkedHashMap<>();
        expectedValidationExampleValue.put("status", 400);
        expectedValidationExampleValue.put(
                "data",
                ValidationErrorResponse.builder()
                        .errors(Map.of("field", "에러 메시지"))
                        .build());
        expectedValidationExampleValue.put("message", "Wrong Request");
        assertThat(validationExample.getValue()).isEqualTo(expectedValidationExampleValue);

        Schema<?> schema = requireNotNull(mediaType.getSchema());
        assertThat(schema).isInstanceOf(ComposedSchema.class);

        ComposedSchema composedSchema = (ComposedSchema) schema;
        assertThat(composedSchema.getOneOf()).hasSize(2);

        ObjectSchema businessSchema = (ObjectSchema) composedSchema.getOneOf().get(0);
        assertThat(businessSchema.getProperties()).containsKeys("status", "data", "message");

        ObjectSchema validationSchema = (ObjectSchema) composedSchema.getOneOf().get(1);
        ObjectSchema validationDataSchema =
                (ObjectSchema) validationSchema.getProperties().get("data");
        MapSchema errorsSchema =
                (MapSchema) validationDataSchema.getProperties().get("errors");
        assertThat(errorsSchema.getAdditionalProperties()).isNotNull();
    }

    @Test
    @DisplayName("일반 에러 응답에는 단일 비즈니스 에러 스키마를 설정한다")
    void customize_withNotFoundAnnotation_addsBusinessErrorSchema() throws NoSuchMethodException {
        // Given
        Operation operation = new Operation();
        HandlerMethod handlerMethod = createHandlerMethod("notFound");

        // When
        Operation customized = customizer.customize(operation, handlerMethod);

        // Then
        ApiResponse response = requireNotNull(customized.getResponses().get("404"));
        assertThat(response.getDescription()).isEqualTo("리소스 미존재");

        MediaType mediaType = requireNotNull(response.getContent().get("application/json"));
        assertThat(mediaType.getExamples()).containsOnlyKeys("리소스 없음");
        assertThat(mediaType.getSchema()).isInstanceOf(ObjectSchema.class);
        assertThat(mediaType.getSchema()).isNotInstanceOf(ComposedSchema.class);

        ObjectSchema schema = (ObjectSchema) requireNotNull(mediaType.getSchema());
        assertThat(schema.getProperties()).containsKeys("status", "data", "message");
    }

    @Test
    @DisplayName("기존 응답 설명과 스키마가 있으면 덮어쓰지 않고 예시만 추가한다")
    void customize_withExistingResponse_preservesDescriptionAndSchema() throws NoSuchMethodException {
        // Given
        Schema<?> existingSchema = new ObjectSchema().description("기존 스키마");
        MediaType existingMediaType = new MediaType().schema(existingSchema);
        ApiResponse existingResponse = new ApiResponse()
                .description("기존 설명")
                .content(new Content().addMediaType("application/json", existingMediaType));
        Operation operation = new Operation().responses(new ApiResponses().addApiResponse("403", existingResponse));
        HandlerMethod handlerMethod = createHandlerMethod("forbidden");

        // When
        Operation customized = customizer.customize(operation, handlerMethod);

        // Then
        ApiResponse response = requireNotNull(customized.getResponses().get("403"));
        assertThat(response.getDescription()).isEqualTo("기존 설명");

        MediaType mediaType = requireNotNull(response.getContent().get("application/json"));
        assertThat(mediaType.getSchema()).isSameAs(existingSchema);
        assertThat(mediaType.getExamples()).containsKey("권한 없음");
    }

    @Test
    @DisplayName("에러 코드 어노테이션이 없으면 기존 Operation을 그대로 반환한다")
    void customize_withoutAnnotation_returnsOriginalOperation() throws NoSuchMethodException {
        // Given
        Operation operation = new Operation();
        HandlerMethod handlerMethod = createHandlerMethod("withoutAnnotation");

        // When
        Operation customized = customizer.customize(operation, handlerMethod);

        // Then
        assertThat(customized).isSameAs(operation);
        assertThat(customized.getResponses()).isNull();
    }

    private HandlerMethod createHandlerMethod(String methodName) throws NoSuchMethodException {
        return new HandlerMethod(controller, controller.getClass().getMethod(methodName));
    }

    private static class TestController {
        @ApiErrorCodeResponse(
                statusType = TestStatus.class,
                values = {"BAD_REQUEST_ONE", "BAD_REQUEST_TWO"})
        public void badRequest() {}

        @ApiErrorCodeResponse(
                statusType = TestStatus.class,
                values = {"NOT_FOUND"})
        public void notFound() {}

        @ApiErrorCodeResponse(
                statusType = TestStatus.class,
                values = {"FORBIDDEN"})
        public void forbidden() {}

        public void withoutAnnotation() {}
    }

    private enum TestStatus implements StatusIfs {
        BAD_REQUEST_ONE(400, 1400, "잘못된 요청"),
        BAD_REQUEST_TWO(400, 1401, "중복 요청"),
        FORBIDDEN(403, 1403, "권한 없음"),
        NOT_FOUND(404, 1404, "리소스 없음"),
        ;

        private final int httpStatusCode;
        private final int customStatusCode;
        private final String description;

        TestStatus(int httpStatusCode, int customStatusCode, String description) {
            this.httpStatusCode = httpStatusCode;
            this.customStatusCode = customStatusCode;
            this.description = description;
        }

        @Override
        public int getHttpStatusCode() {
            return httpStatusCode;
        }

        @Override
        public int getCustomStatusCode() {
            return customStatusCode;
        }

        @Override
        public String getDescription() {
            return description;
        }
    }
}
