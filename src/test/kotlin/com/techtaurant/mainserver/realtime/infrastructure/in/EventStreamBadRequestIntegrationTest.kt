package com.techtaurant.mainserver.realtime.infrastructure.`in`

import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType

@DisplayName("실시간 연결의 잘못된 요청 통합 테스트")
class EventStreamBadRequestIntegrationTest : RealtimeIntegrationTest() {
    @Test
    @DisplayName("이벤트 스트림을 요청해도 connectionId가 없으면 400과 그 값의 이름을 JSON으로 받는다")
    fun openEventStream_missingConnectionId_returnsJsonBadRequest() {
        // When
        val response =
            jwtTokenProvider.requestAs(user)
                .accept(MediaType.TEXT_EVENT_STREAM_VALUE)
                .get("/api/events/stream")
                .then()

        // Then
        response.isJsonBadRequest("Missing value")
    }

    @Test
    @DisplayName("이벤트 스트림을 요청해도 connectionId가 UUID가 아니면 400과 그 값의 이름을 JSON으로 받는다")
    fun openEventStream_nonUuidConnectionId_returnsJsonBadRequest() {
        // When
        val response =
            jwtTokenProvider.requestAs(user)
                .accept(MediaType.TEXT_EVENT_STREAM_VALUE)
                .queryParam("connectionId", "abc")
                .get("/api/events/stream")
                .then()

        // Then
        response.isJsonBadRequest("Invalid value")
    }

    @Test
    @DisplayName("이벤트 스트림을 요청해도 없는 주소면 404를 JSON으로 받는다")
    fun api_unknownPathWithEventStreamAccept_returnsJsonNotFound() {
        // When
        val response =
            jwtTokenProvider.requestAs(user)
                .accept(MediaType.TEXT_EVENT_STREAM_VALUE)
                .get("/api/nope")
                .then()

        // Then
        response
            .statusCode(HttpStatus.NOT_FOUND.value())
            .contentType(ContentType.JSON)
            .body("status", equalTo(HttpStatus.NOT_FOUND.value()))
            .body("data", nullValue())
    }

    private fun ValidatableResponse.isJsonBadRequest(connectionIdError: String): ValidatableResponse =
        statusCode(HttpStatus.BAD_REQUEST.value())
            .contentType(ContentType.JSON)
            .body("status", equalTo(HttpStatus.BAD_REQUEST.value()))
            .body("data.errors", equalTo(mapOf("connectionId" to connectionIdError)))
}
