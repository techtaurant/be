package com.techtaurant.mainserver.base;

import org.mockito.Mockito;

/**
 * 스텁하지 않은 호출을 실패로 처리하는 mock을 만든다.
 *
 * Mockito의 기본 mock은 스텁하지 않은 호출에 null·0·빈 값을 돌려주어, 예상하지 못한 협력 객체 호출이 조용히 지나간다.
 * 그런 호출이 바로 드러나도록 기본 응답을 예외로 바꾼다. 스텁은 {@code doReturn(...).when(mock).method(...)} 꼴로 건다.
 */
public final class StrictMocks {
    private StrictMocks() {}

    public static <T> T strictMock(Class<T> type) {
        return Mockito.mock(type, invocation -> {
            // 실패 메시지를 만들 때 mock의 toString이 불리므로 이것만 Mockito 기본 응답에 맡긴다.
            boolean isToString = invocation.getMethod().getName().equals("toString")
                    && invocation.getMethod().getParameterCount() == 0;
            if (isToString) {
                return Mockito.RETURNS_DEFAULTS.answer(invocation);
            }
            throw new UnstubbedCallException("스텁하지 않은 호출: " + invocation);
        });
    }

    public static final class UnstubbedCallException extends RuntimeException {
        private UnstubbedCallException(String message) {
            super(message);
        }
    }
}
