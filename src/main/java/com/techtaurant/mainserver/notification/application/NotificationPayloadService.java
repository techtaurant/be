package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import java.util.List;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationPayloadService {
    private final MessageSource messageSource;

    public String buildPayload(String messageKey, List<String> messageArguments, Locale locale) {
        String messageHtml = buildMessage(messageKey, locale, messageArguments);

        return "<div><span>" + messageHtml + "</span></div>";
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #buildPayload(String, List, Locale)}를 수행합니다.
     */
    public String buildPayload(String messageKey, List<String> messageArguments) {
        return buildPayload(messageKey, messageArguments, null);
    }

    public String resolveThumbnailUrl(NotificationPayloadMedia media) {
        return media.getUrl();
    }

    private String buildMessage(String key, Locale locale, List<String> args) {
        Locale resolvedLocale = locale != null ? locale : LocaleContextHolder.getLocale();
        String localizedMessage = messageSource.getMessage(key, args.toArray(new String[0]), resolvedLocale);

        return UnicodeWhitespace.trim(localizedMessage);
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    public static class NotificationPayloadMedia {
        @NonNull
        String url;
    }
}
