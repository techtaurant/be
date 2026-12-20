package com.techtaurant.mainserver.common.status;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

/**
 * 요청의 Accept-Language 헤더에 맞춰 상태 코드의 응답 메시지를 번역한다.
 * 보안 필터처럼 DispatcherServlet을 거치지 않는 응답도 같은 언어 규칙을 따르도록 요청에서 직접 언어를 정하며,
 * 지원하지 않는 언어이거나 헤더가 없으면 영어로 응답한다.
 */
@Component
public class StatusMessageResolver {
    private static final List<Locale> SUPPORTED_RESPONSE_LOCALES =
            List.of(Locale.KOREAN, Locale.ENGLISH, Locale.CHINESE, Locale.JAPANESE);

    private final MessageSource messageSource;
    private final AcceptHeaderLocaleResolver acceptLanguageLocaleResolver;

    public StatusMessageResolver(MessageSource messageSource) {
        this.messageSource = messageSource;
        this.acceptLanguageLocaleResolver = new AcceptHeaderLocaleResolver();
        this.acceptLanguageLocaleResolver.setSupportedLocales(SUPPORTED_RESPONSE_LOCALES);
        this.acceptLanguageLocaleResolver.setDefaultLocale(Locale.ENGLISH);
    }

    public String resolve(StatusIfs status, HttpServletRequest request) {
        Locale responseLocale = acceptLanguageLocaleResolver.resolveLocale(request);
        return messageSource.getMessage(messageKeyOf(status), null, responseLocale);
    }

    static String messageKeyOf(StatusIfs status) {
        return "status." + status.getCustomStatusCode();
    }
}
