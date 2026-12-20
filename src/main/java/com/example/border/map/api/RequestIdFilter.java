// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\RequestIdFilter.java
package com.example.border.map.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 为每个请求建立关联标识。
 *
 * <p>客户端传来的标识会被采纳（便于把外部系统的一次调用串起来），但必须是有限的、
 * 安全的字符集；否则伪造标识可以污染日志、甚至造成日志注入。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    /** 响应头与 MDC 中使用的键。 */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    /** MDC 键，日志格式据此输出。 */
    public static final String REQUEST_ID_MDC_KEY = "requestId";

    private static final int MAX_REQUEST_ID_LENGTH = 128;
    private static final String ALLOWED_REQUEST_ID = "[A-Za-z0-9._:-]+";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = sanitize(request.getHeader(REQUEST_ID_HEADER))
                .orElseGet(() -> UUID.randomUUID().toString());
        response.setHeader(REQUEST_ID_HEADER, requestId);
        MDC.put(REQUEST_ID_MDC_KEY, requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // 线程会被容器复用，不清理会把上一个请求的标识带到下一个请求的日志里。
            MDC.remove(REQUEST_ID_MDC_KEY);
        }
    }

    private static Optional<String> sanitize(String candidate) {
        if (candidate == null) {
            return Optional.empty();
        }
        String trimmed = candidate.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REQUEST_ID_LENGTH || !trimmed.matches(ALLOWED_REQUEST_ID)) {
            return Optional.empty();
        }
        return Optional.of(trimmed);
    }
}
