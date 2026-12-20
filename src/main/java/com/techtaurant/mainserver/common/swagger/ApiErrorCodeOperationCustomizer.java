package com.techtaurant.mainserver.common.swagger;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.ValidationErrorResponse;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.status.StatusIfs;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MapSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.lang.reflect.AnnotatedElement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

@Component
public class ApiErrorCodeOperationCustomizer implements OperationCustomizer {
    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        List<ApiErrorCodeResponse> annotations = collectAnnotations(handlerMethod);
        if (annotations.isEmpty()) {
            return operation;
        }

        if (operation.getResponses() == null) {
            operation.setResponses(new ApiResponses());
        }

        List<StatusIfs> statusEntries = extractStatusEntries(annotations);
        Map<String, List<StatusIfs>> groupedByHttpStatus = new LinkedHashMap<>();
        for (StatusIfs status : statusEntries) {
            groupedByHttpStatus
                    .computeIfAbsent(String.valueOf(status.getHttpStatusCode()), httpStatusCode -> new ArrayList<>())
                    .add(status);
        }

        groupedByHttpStatus.forEach(
                (httpStatusCode, statuses) -> addErrorResponse(operation, httpStatusCode, statuses));

        return operation;
    }

    private List<ApiErrorCodeResponse> collectAnnotations(HandlerMethod handlerMethod) {
        List<ApiErrorCodeResponse> methodAnnotations = collectAnnotations(handlerMethod.getMethod());
        List<ApiErrorCodeResponse> classAnnotations = collectAnnotations(handlerMethod.getBeanType());

        Map<String, ApiErrorCodeResponse> distinctAnnotations = new LinkedHashMap<>();
        for (ApiErrorCodeResponse annotation : methodAnnotations) {
            distinctAnnotations.putIfAbsent(distinctKeyOf(annotation), annotation);
        }
        for (ApiErrorCodeResponse annotation : classAnnotations) {
            distinctAnnotations.putIfAbsent(distinctKeyOf(annotation), annotation);
        }
        return new ArrayList<>(distinctAnnotations.values());
    }

    private String distinctKeyOf(ApiErrorCodeResponse annotation) {
        return annotation.statusType().getCanonicalName() + ":" + String.join(",", annotation.values());
    }

    private List<ApiErrorCodeResponse> collectAnnotations(AnnotatedElement element) {
        List<ApiErrorCodeResponse> annotations =
                new ArrayList<>(AnnotatedElementUtils.findAllMergedAnnotations(element, ApiErrorCodeResponse.class));
        for (ApiErrorCodeResponses groupedAnnotation :
                AnnotatedElementUtils.findAllMergedAnnotations(element, ApiErrorCodeResponses.class)) {
            annotations.addAll(Arrays.asList(groupedAnnotation.value()));
        }

        return annotations;
    }

    private List<StatusIfs> extractStatusEntries(List<ApiErrorCodeResponse> annotations) {
        List<StatusIfs> statusEntries = new ArrayList<>();
        for (ApiErrorCodeResponse annotation : annotations) {
            Class<? extends StatusIfs> enumClass = annotation.statusType();
            StatusIfs[] enumConstants = enumClass.getEnumConstants();
            List<StatusIfs> allConstants = enumConstants != null ? Arrays.asList(enumConstants) : List.of();
            String[] requestedValues = annotation.values();

            if (requestedValues.length == 0) {
                statusEntries.addAll(allConstants);
            } else {
                Set<String> valueNames = Set.copyOf(Arrays.asList(requestedValues));
                for (StatusIfs status : allConstants) {
                    if (valueNames.contains(((Enum<?>) status).name())) {
                        statusEntries.add(status);
                    }
                }
            }
        }
        return statusEntries;
    }

    private void addErrorResponse(Operation operation, String httpStatusCode, List<StatusIfs> statuses) {
        io.swagger.v3.oas.models.responses.ApiResponse existing =
                operation.getResponses() != null ? operation.getResponses().get(httpStatusCode) : null;
        io.swagger.v3.oas.models.responses.ApiResponse response =
                existing != null ? existing : new io.swagger.v3.oas.models.responses.ApiResponse();

        if (response.getDescription() == null || response.getDescription().isBlank()) {
            response.setDescription(resolveDescription(httpStatusCode));
        }

        Content content = response.getContent() != null ? response.getContent() : new Content();
        MediaType existingMediaType = content.get("application/json");
        MediaType mediaType = existingMediaType != null ? existingMediaType : new MediaType();

        for (StatusIfs status : statuses) {
            Example example = new Example();
            example.setValue(buildErrorExampleValue(status));
            example.setDescription(status.getDescription());
            mediaType.addExamples(resolveExampleName(status), example);
        }

        boolean hasValidationError = httpStatusCode.equals("400");
        if (hasValidationError) {
            addValidationErrorExample(mediaType);
        }

        if (mediaType.getSchema() == null) {
            if (hasValidationError) {
                mediaType.setSchema(
                        new ComposedSchema().addOneOfItem(businessErrorSchema()).addOneOfItem(validationErrorSchema()));
            } else {
                mediaType.setSchema(businessErrorSchema());
            }
        }

        content.addMediaType("application/json", mediaType);
        response.setContent(content);
        operation.getResponses().addApiResponse(httpStatusCode, response);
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

    private Map<String, Object> buildErrorExampleValue(StatusIfs status) {
        ApiResponse<Object> errorResponse = ApiResponse.error(status, status.getDescription());
        Map<String, Object> exampleValue = new LinkedHashMap<>();
        exampleValue.put("status", errorResponse.getStatus());
        exampleValue.put("data", errorResponse.getData());
        exampleValue.put("message", errorResponse.getMessage());
        return exampleValue;
    }

    private void addValidationErrorExample(MediaType mediaType) {
        ValidationErrorResponse validationData = ValidationErrorResponse.builder()
                .errors(Map.of("field", "에러 메시지"))
                .build();
        ApiResponse<ValidationErrorResponse> validationResponse = ApiResponse.error(
                DefaultStatus.BAD_REQUEST, DefaultStatus.BAD_REQUEST.getDescription(), validationData);
        Map<String, Object> exampleValue = new LinkedHashMap<>();
        exampleValue.put("status", validationResponse.getStatus());
        exampleValue.put("data", validationResponse.getData());
        exampleValue.put("message", validationResponse.getMessage());

        Example example = new Example();
        example.setValue(exampleValue);
        example.setDescription(DefaultStatus.BAD_REQUEST.getDescription());
        mediaType.addExamples("Validation 에러", example);
    }

    private String resolveDescription(String httpStatusCode) {
        return switch (httpStatusCode) {
            case "400" -> "입력값 검증 실패 또는 비즈니스 규칙 위반";
            case "401" -> "인증 필요";
            case "403" -> "권한 없음";
            case "404" -> "리소스 미존재";
            case "409" -> "동시 요청 충돌";
            case "500" -> "서버 오류";
            default -> "에러";
        };
    }

    private String resolveExampleName(StatusIfs status) {
        return status.getDescription();
    }
}
