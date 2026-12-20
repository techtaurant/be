package com.techtaurant.mainserver.common.util;

/**
 * Kotlin 표준 라이브러리의 {@code requireNotNull}과 같은 예외로 null을 거른다.
 *
 * {@code Objects.requireNonNull}은 NullPointerException을 던지므로, 그것으로 바꾸면 예외 타입과 메시지가 달라진다.
 */
public final class RequiredValue {
    private RequiredValue() {}

    public static <T> T requireNotNull(T value) {
        if (value == null) {
            throw new IllegalArgumentException("Required value was null.");
        }
        return value;
    }
}
