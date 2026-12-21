package com.techtaurant.mainserver.security.config;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import io.opentelemetry.api.trace.Span;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class TransactionIdMdcFilter extends OncePerRequestFilter {
    public static final String TRANSACTION_ID_HEADER = "X-Transaction-Id";
    public static final String TRANSACTION_ID_MDC_KEY = "transactionId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // 클라이언트가 전달한 값을 우선 쓰고, 없으면 서버에서 새 transaction id를 만든다.
        String requestedTransactionId = request.getHeader(TRANSACTION_ID_HEADER);
        String transactionId = requestedTransactionId != null && !UnicodeWhitespace.isBlank(requestedTransactionId)
                ? requestedTransactionId
                : UUID.randomUUID().toString();

        response.setHeader(TRANSACTION_ID_HEADER, transactionId);
        MDC.put(TRANSACTION_ID_MDC_KEY, transactionId);
        Span currentSpan = Span.current();

        // 로그와 trace가 같은 키로 묶이도록 MDC 값과 현재 span attribute를 함께 맞춘다.
        if (currentSpan.getSpanContext().isValid()) {
            currentSpan.setAttribute("app.transaction_id", transactionId);
            currentSpan.setAttribute("http.request.header.x_transaction_id", transactionId);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(TRANSACTION_ID_MDC_KEY);
        }
    }
}
