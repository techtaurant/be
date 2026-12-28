package com.techtaurant.mainserver.common.exception

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.ValidationErrorResponse
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusMessageResolver
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingPathVariableException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.resource.NoResourceFoundException

/**
 * 애플리케이션 전역 예외를 중앙에서 처리하는 핸들러
 *
 * - Validation 에러: 검증 실패한 모든 필드 정보를 반환
 * - ApiException: 커스텀 상태 코드 기반 에러 응답 반환
 * - 일반 Exception: UNKNOWN_EXCEPTION 상태로 반환하고 상세 로깅
 */
@RestControllerAdvice
class GlobalExceptionHandler(
    private val statusMessageResolver: StatusMessageResolver,
) {
    private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    /**
     * @RequestBody @Valid 검증 실패 시 발생하는 예외를 처리한다.
     * 검증 실패한 모든 필드와 에러 메시지를 반환한다.
     */
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleMethodArgumentNotValidException(
        exception: MethodArgumentNotValidException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<ValidationErrorResponse>> {
        val errors =
            exception.bindingResult.fieldErrors.associate { fieldError ->
                fieldError.field to (fieldError.defaultMessage ?: "Invalid value")
            }

        log.warn("Validation failed: {}", errors)

        val validationErrorResponse = ValidationErrorResponse(errors)
        val errorMessage = statusMessageResolver.resolve(DefaultStatus.BAD_REQUEST, request)
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(DefaultStatus.BAD_REQUEST, errorMessage, validationErrorResponse))
    }

    /**
     * @Validated @PathVariable/@RequestParam 검증 실패 시 발생하는 예외를 처리한다.
     */
    @ExceptionHandler(ConstraintViolationException::class)
    fun handleConstraintViolationException(
        exception: ConstraintViolationException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<ValidationErrorResponse>> {
        val errors =
            exception.constraintViolations.associate { violation ->
                violation.propertyPath.toString() to (violation.message ?: "Invalid value")
            }

        log.warn("Constraint violation: {}", errors)

        val validationErrorResponse = ValidationErrorResponse(errors)
        val errorMessage = statusMessageResolver.resolve(DefaultStatus.BAD_REQUEST, request)
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(DefaultStatus.BAD_REQUEST, errorMessage, validationErrorResponse))
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleMethodArgumentTypeMismatchException(
        exception: MethodArgumentTypeMismatchException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<ValidationErrorResponse>> =
        createBadRequestValueResponse(exception, request, exception.name, "Invalid value")

    @ExceptionHandler(MissingPathVariableException::class)
    fun handleMissingPathVariableException(
        exception: MissingPathVariableException,
        request: HttpServletRequest,
    ): ResponseEntity<out ApiResponse<out Any?>> {
        // 보낸 값이 공백이어서가 아니라 매핑 주소에 변수가 없어서 난 예외는 서버의 잘못이다.
        if (!exception.isMissingAfterConversion) {
            return handleException(exception, request)
        }
        return createBadRequestValueResponse(exception, request, exception.variableName, "Invalid value")
    }

    @ExceptionHandler(MissingServletRequestParameterException::class)
    fun handleMissingServletRequestParameterException(
        exception: MissingServletRequestParameterException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<ValidationErrorResponse>> =
        createBadRequestValueResponse(exception, request, exception.parameterName, "Missing value")

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleHttpMessageNotReadableException(
        exception: HttpMessageNotReadableException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<Any?>> {
        logBadRequest(exception, request, matchedPathPatternOf(request))
        return createErrorResponse(DefaultStatus.BAD_REQUEST, request)
    }

    @ExceptionHandler(NoResourceFoundException::class)
    fun handleNoResourceFoundException(
        exception: NoResourceFoundException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<Any?>> {
        logBadRequest(exception, request, request.requestURI)
        return createErrorResponse(DefaultStatus.NOT_FOUND, request)
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun handleHttpRequestMethodNotSupportedException(
        exception: HttpRequestMethodNotSupportedException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<Any?>> {
        logBadRequest(exception, request, request.requestURI)
        return createErrorResponse(DefaultStatus.METHOD_NOT_ALLOWED, request, exception.headers)
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun handleHttpMediaTypeNotSupportedException(
        exception: HttpMediaTypeNotSupportedException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<Any?>> {
        logBadRequest(exception, request, request.requestURI)
        return createErrorResponse(DefaultStatus.UNSUPPORTED_MEDIA_TYPE, request)
    }

    /**
     * 비즈니스 로직에서 발생하는 ApiException을 처리한다.
     */
    @ExceptionHandler(ApiException::class)
    fun handleApiException(
        exception: ApiException,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<Any?>> {
        log.info("ApiException: status={}, detail={}", exception.status, exception.detail)

        val errorMessage = statusMessageResolver.resolve(exception.status, request)
        return ResponseEntity
            .status(exception.status.getHttpStatusCode())
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(exception.status, errorMessage))
    }

    /**
     * 상대가 이미 끊은 연결에 쓰려 할 때 발생하는 예외를 처리한다. 받을 상대가 없으므로 본문을 쓰지 않는다.
     */
    @ExceptionHandler(AsyncRequestNotUsableException::class)
    fun handleAsyncRequestNotUsableException(exception: AsyncRequestNotUsableException) {
        log.debug("Client disconnected: {}", exception.message)
    }

    /**
     * 예상치 못한 예외를 처리한다.
     * UNKNOWN_EXCEPTION 상태로 반환하고, 디버깅을 위해 요청 정보와 스택 트레이스를 로깅한다.
     */
    @ExceptionHandler(Exception::class)
    fun handleException(
        exception: Exception,
        request: HttpServletRequest,
    ): ResponseEntity<ApiResponse<Any?>> {
        log.error(
            "Unhandled exception occurred: method={}, uri={}, queryString={}",
            request.method,
            request.requestURI,
            request.queryString,
            exception,
        )

        val errorMessage = statusMessageResolver.resolve(DefaultStatus.UNKNOWN_EXCEPTION, request)
        return ResponseEntity
            .status(HttpStatus.INTERNAL_SERVER_ERROR)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(DefaultStatus.UNKNOWN_EXCEPTION, errorMessage))
    }

    private fun createBadRequestValueResponse(
        exception: Exception,
        request: HttpServletRequest,
        valueName: String,
        errorMessage: String,
    ): ResponseEntity<ApiResponse<ValidationErrorResponse>> {
        logBadRequest(exception, request, matchedPathPatternOf(request), valueName)

        val validationErrorResponse = ValidationErrorResponse(mapOf(valueName to errorMessage))
        val statusMessage = statusMessageResolver.resolve(DefaultStatus.BAD_REQUEST, request)
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(DefaultStatus.BAD_REQUEST, statusMessage, validationErrorResponse))
    }

    private fun createErrorResponse(
        status: DefaultStatus,
        request: HttpServletRequest,
        headers: HttpHeaders = HttpHeaders.EMPTY,
    ): ResponseEntity<ApiResponse<Any?>> =
        ResponseEntity
            .status(status.getHttpStatusCode())
            .headers(headers)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(status, statusMessageResolver.resolve(status, request)))

    // 예외의 메시지에는 보낸 값과 내부 클래스 이름이 들어 있어 예외 이름만 남긴다.
    private fun logBadRequest(
        exception: Exception,
        request: HttpServletRequest,
        path: String,
        valueName: String? = null,
    ) {
        log.warn(
            "Bad request: method={}, path={}, exception={}, valueName={}",
            request.method,
            path,
            exception.javaClass.simpleName,
            valueName,
        )
    }

    // 요청 주소에는 보낸 id가 그대로 들어 있어 `{postId}`처럼 이름만 있는 매핑 주소를 쓴다.
    private fun matchedPathPatternOf(request: HttpServletRequest): String =
        request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE).toString()
}
