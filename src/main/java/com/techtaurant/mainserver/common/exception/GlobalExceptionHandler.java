package com.techtaurant.mainserver.common.exception;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.ValidationErrorResponse;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.status.StatusMessageResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 애플리케이션 전역 예외를 중앙에서 처리하는 핸들러
 *
 * - Validation 에러: 검증 실패한 모든 필드 정보를 반환
 * - ApiException: 커스텀 상태 코드 기반 에러 응답 반환
 * - 일반 Exception: UNKNOWN_EXCEPTION 상태로 반환하고 상세 로깅
 */
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final StatusMessageResolver statusMessageResolver;

    /**
     * @RequestBody @Valid 검증 실패 시 발생하는 예외를 처리한다.
     * 검증 실패한 모든 필드와 에러 메시지를 반환한다.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<ValidationErrorResponse>> handleMethodArgumentNotValidException(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            String defaultMessage = fieldError.getDefaultMessage();
            errors.put(fieldError.getField(), defaultMessage != null ? defaultMessage : "Invalid value");
        }

        log.warn("Validation failed: {}", errors);

        ValidationErrorResponse validationErrorResponse =
                ValidationErrorResponse.builder().errors(errors).build();
        String errorMessage = statusMessageResolver.resolve(DefaultStatus.BAD_REQUEST, request);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(DefaultStatus.BAD_REQUEST, errorMessage, validationErrorResponse));
    }

    /**
     * @Validated @PathVariable/@RequestParam 검증 실패 시 발생하는 예외를 처리한다.
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<ValidationErrorResponse>> handleConstraintViolationException(
            ConstraintViolationException exception, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : exception.getConstraintViolations()) {
            String message = violation.getMessage();
            errors.put(violation.getPropertyPath().toString(), message != null ? message : "Invalid value");
        }

        log.warn("Constraint violation: {}", errors);

        ValidationErrorResponse validationErrorResponse =
                ValidationErrorResponse.builder().errors(errors).build();
        String errorMessage = statusMessageResolver.resolve(DefaultStatus.BAD_REQUEST, request);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(DefaultStatus.BAD_REQUEST, errorMessage, validationErrorResponse));
    }

    /**
     * 비즈니스 로직에서 발생하는 ApiException을 처리한다.
     */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse<Object>> handleApiException(ApiException exception, HttpServletRequest request) {
        log.info("ApiException: status={}, detail={}", exception.getStatus(), exception.getDetail());

        String errorMessage = statusMessageResolver.resolve(exception.getStatus(), request);
        return ResponseEntity.status(exception.getStatus().getHttpStatusCode())
                .body(ApiResponse.error(exception.getStatus(), errorMessage));
    }

    /**
     * 예상치 못한 예외를 처리한다.
     * UNKNOWN_EXCEPTION 상태로 반환하고, 디버깅을 위해 요청 정보와 스택 트레이스를 로깅한다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleException(Exception exception, HttpServletRequest request) {
        log.error(
                "Unhandled exception occurred: method={}, uri={}, queryString={}",
                request.getMethod(),
                request.getRequestURI(),
                request.getQueryString(),
                exception);

        String errorMessage = statusMessageResolver.resolve(DefaultStatus.UNKNOWN_EXCEPTION, request);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(DefaultStatus.UNKNOWN_EXCEPTION, errorMessage));
    }
}
