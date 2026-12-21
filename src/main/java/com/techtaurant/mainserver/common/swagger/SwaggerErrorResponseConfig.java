package com.techtaurant.mainserver.common.swagger;

import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.status.StatusIfs;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MapSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

@Configuration
public class SwaggerErrorResponseConfig {
    private static final List<JwtStatus> COMMON_AUTHENTICATION_ERRORS = List.of(
            JwtStatus.AUTHENTICATION_REQUIRED,
            JwtStatus.ACCESS_TOKEN_EXPIRED,
            JwtStatus.ACCESS_DENIED,
            JwtStatus.INVALID_TOKEN,
            JwtStatus.MALFORMED_TOKEN,
            JwtStatus.UNSUPPORTED_TOKEN,
            JwtStatus.UNKNOWN_ERROR);

    @Bean
    public OperationCustomizer apiErrorResponseCustomizer() {
        return (operation, handlerMethod) -> {
            ApiErrorResponses apiErrorResponses = findApiErrorResponses(handlerMethod);
            if (apiErrorResponses == null) {
                return operation;
            }

            Map<Integer, List<SwaggerErrorExample>> groupedExamples = groupExamples(apiErrorResponses);
            ApiResponses responses = operation.getResponses();
            if (responses == null) {
                responses = new ApiResponses();
                operation.setResponses(responses);
            }

            for (Map.Entry<Integer, List<SwaggerErrorExample>> entry : groupedExamples.entrySet()) {
                int httpStatusCode = entry.getKey();
                responses.addApiResponse(
                        String.valueOf(httpStatusCode), buildApiResponse(httpStatusCode, entry.getValue()));
            }

            return operation;
        };
    }

    private ApiErrorResponses findApiErrorResponses(HandlerMethod handlerMethod) {
        ApiErrorResponses methodAnnotation =
                AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), ApiErrorResponses.class);
        if (methodAnnotation != null) {
            return methodAnnotation;
        }
        return AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getBeanType(), ApiErrorResponses.class);
    }

    private Map<Integer, List<SwaggerErrorExample>> groupExamples(ApiErrorResponses apiErrorResponses) {
        Map<Integer, List<SwaggerErrorExample>> groupedExamples = new LinkedHashMap<>();

        for (StatusIfs status : buildStatuses(apiErrorResponses)) {
            groupedExamples
                    .computeIfAbsent(status.getHttpStatusCode(), httpStatusCode -> new ArrayList<>())
                    .add(SwaggerErrorExample.builder()
                            .key(status.getClass().getSimpleName() + "_" + status)
                            .status(status.getCustomStatusCode())
                            .message(status.getDescription())
                            .build());
        }

        if (apiErrorResponses.includeValidationError()) {
            groupedExamples
                    .computeIfAbsent(400, httpStatusCode -> new ArrayList<>())
                    .add(SwaggerErrorExample.builder()
                            .key("validation_error")
                            .status(DefaultStatus.BAD_REQUEST.getCustomStatusCode())
                            .message(DefaultStatus.BAD_REQUEST.getDescription())
                            .data(Map.of("errors", Map.of("field", "유효하지 않은 값입니다")))
                            .isValidationError(true)
                            .build());
        }

        groupedExamples
                .computeIfAbsent(500, httpStatusCode -> new ArrayList<>())
                .add(SwaggerErrorExample.builder()
                        .key("default_unknown_exception")
                        .status(DefaultStatus.UNKNOWN_EXCEPTION.getCustomStatusCode())
                        .message(DefaultStatus.UNKNOWN_EXCEPTION.getDescription())
                        .build());

        Map<Integer, List<SwaggerErrorExample>> distinctGroupedExamples = new LinkedHashMap<>();
        groupedExamples.forEach((httpStatusCode, examples) -> {
            Map<String, SwaggerErrorExample> distinctExamples = new LinkedHashMap<>();
            for (SwaggerErrorExample example : examples) {
                distinctExamples.putIfAbsent(example.getKey(), example);
            }
            distinctGroupedExamples.put(httpStatusCode, new ArrayList<>(distinctExamples.values()));
        });
        return distinctGroupedExamples;
    }

    private List<StatusIfs> buildStatuses(ApiErrorResponses apiErrorResponses) {
        List<StatusIfs> statuses = new ArrayList<>();

        statuses.addAll(Arrays.asList(apiErrorResponses.comments()));
        statuses.addAll(Arrays.asList(apiErrorResponses.defaults()));
        statuses.addAll(Arrays.asList(apiErrorResponses.jwts()));
        statuses.addAll(Arrays.asList(apiErrorResponses.oauths()));
        statuses.addAll(Arrays.asList(apiErrorResponses.posts()));
        statuses.addAll(Arrays.asList(apiErrorResponses.users()));

        if (apiErrorResponses.includeAuthenticationErrors()) {
            statuses.addAll(COMMON_AUTHENTICATION_ERRORS);
        }

        Map<String, StatusIfs> distinctStatuses = new LinkedHashMap<>();
        for (StatusIfs status : statuses) {
            distinctStatuses.putIfAbsent(status.getClass().getName() + ":" + status.getCustomStatusCode(), status);
        }
        return new ArrayList<>(distinctStatuses.values());
    }

    private ApiResponse buildApiResponse(int httpStatusCode, List<SwaggerErrorExample> examples) {
        MediaType mediaType = new MediaType().schema(buildSchema(examples)).examples(buildExamples(examples));

        return new ApiResponse()
                .description(resolveDescription(httpStatusCode))
                .content(new Content().addMediaType("application/json", mediaType));
    }

    private Schema<?> buildSchema(List<SwaggerErrorExample> examples) {
        boolean hasValidationExample = examples.stream().anyMatch(SwaggerErrorExample::getIsValidationError);
        boolean hasBusinessExample = examples.stream().anyMatch(example -> !example.getIsValidationError());

        if (hasValidationExample && hasBusinessExample) {
            return new ComposedSchema().addOneOfItem(validationErrorSchema()).addOneOfItem(businessErrorSchema());
        } else if (hasValidationExample) {
            return validationErrorSchema();
        } else {
            return businessErrorSchema();
        }
    }

    private Map<String, Example> buildExamples(List<SwaggerErrorExample> examples) {
        Map<String, Example> exampleMap = new LinkedHashMap<>();

        for (SwaggerErrorExample example : examples) {
            Map<String, Object> exampleValue = new LinkedHashMap<>();
            exampleValue.put("status", example.getStatus());
            exampleValue.put("data", example.getData());
            exampleValue.put("message", example.getMessage());
            exampleMap.put(
                    example.getKey(),
                    new Example().summary(example.getMessage()).value(exampleValue));
        }

        return exampleMap;
    }

    private Schema<?> businessErrorSchema() {
        Schema<Object> dataSchema = new Schema<>();
        dataSchema.setDescription("에러 상세 데이터");
        dataSchema.setNullable(true);

        return new ObjectSchema()
                .addProperty(
                        "status", new IntegerSchema().description("커스텀 상태 코드").example(2001))
                .addProperty("data", dataSchema)
                .addProperty("message", new StringSchema().description("에러 메시지").example("게시물을 찾을 수 없습니다"));
    }

    private Schema<?> validationErrorSchema() {
        return new ObjectSchema()
                .addProperty(
                        "status", new IntegerSchema().description("커스텀 상태 코드").example(400))
                .addProperty(
                        "data",
                        new ObjectSchema()
                                .description("검증 오류 상세 정보")
                                .addProperty(
                                        "errors",
                                        new MapSchema()
                                                .description("필드별 검증 오류")
                                                .additionalProperties(new StringSchema())
                                                .example(Map.of("field", "유효하지 않은 값입니다"))))
                .addProperty("message", new StringSchema().description("에러 메시지").example("Wrong Request"));
    }

    private String resolveDescription(int httpStatusCode) {
        return switch (httpStatusCode) {
            case 400 -> "잘못된 요청";
            case 401 -> "인증 실패";
            case 403 -> "권한 없음";
            case 404 -> "리소스를 찾을 수 없음";
            case 500 -> "서버 오류";
            default -> "에러 응답";
        };
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class SwaggerErrorExample {
        @NonNull
        String key;

        int status;

        @NonNull
        String message;

        Object data;

        boolean isValidationError;
    }
}
