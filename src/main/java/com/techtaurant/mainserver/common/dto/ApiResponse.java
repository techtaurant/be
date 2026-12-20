package com.techtaurant.mainserver.common.dto;

import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.status.StatusIfs;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.extern.jackson.Jacksonized;
import org.springframework.http.HttpStatus;

@Getter
@Builder
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ApiResponse<T> {
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    private final int status;

    private final T data;

    @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    private final String message;

    public static <T> ApiResponse<T> ok() {
        return ApiResponse.<T>builder()
                .status(HttpStatus.OK.value())
                .data(null)
                .message(DefaultStatus.OK.getDescription())
                .build();
    }

    public static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.<T>builder()
                .status(HttpStatus.OK.value())
                .data(data)
                .message(DefaultStatus.OK.getDescription())
                .build();
    }

    public static <T> ApiResponse<T> created(T data) {
        return ApiResponse.<T>builder()
                .status(HttpStatus.CREATED.value())
                .data(data)
                .message(DefaultStatus.CREATED.getDescription())
                .build();
    }

    public static <T> ApiResponse<T> error(StatusIfs status, String message) {
        return ApiResponse.<T>builder()
                .status(status.getCustomStatusCode())
                .data(null)
                .message(message)
                .build();
    }

    public static <T> ApiResponse<T> error(StatusIfs status, String message, T data) {
        return ApiResponse.<T>builder()
                .status(status.getCustomStatusCode())
                .data(data)
                .message(message)
                .build();
    }
}
