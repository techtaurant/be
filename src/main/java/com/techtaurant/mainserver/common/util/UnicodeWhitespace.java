package com.techtaurant.mainserver.common.util;

/**
 * Kotlin 표준 라이브러리의 {@code isBlank}·{@code trim}과 같은 기준으로 공백을 판정한다.
 *
 * Java의 {@code String.isBlank}·{@code strip}은 줄바꿈 없는 공백(U+00A0, U+2007, U+202F)을 공백으로 보지 않는다.
 * 붙여 넣은 글이나 수집한 HTML에는 이 문자가 흔하므로, Java 표준 메서드로 바꾸면 빈 값 검증과 저장되는 값이 달라진다.
 */
public final class UnicodeWhitespace {
    private UnicodeWhitespace() {}

    public static boolean isWhitespace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }

    public static boolean isBlank(CharSequence text) {
        for (int index = 0; index < text.length(); index++) {
            if (!isWhitespace(text.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    public static String trim(String text) {
        int startIndex = 0;
        int endIndex = text.length() - 1;
        while (startIndex <= endIndex && isWhitespace(text.charAt(startIndex))) {
            startIndex++;
        }
        while (endIndex >= startIndex && isWhitespace(text.charAt(endIndex))) {
            endIndex--;
        }
        return text.substring(startIndex, endIndex + 1);
    }
}
