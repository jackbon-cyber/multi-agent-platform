// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\TenantResolvingFilter.java
package com.example.border.map.api;

import com.example.border.map.api.error.ErrorResponse;
import com.example.border.map.application.tenant.TenantContext;
import com.example.border.map.config.TenantProperties;
import com.example.border.map.domain.shared.TenantId;
import com.example.border.map.shared.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 从 API key 推导租户并写入上下文。
 *
 * <p>关键点：只读 {@code X-API-Key}，完全不看请求里的 {@code tenantId} 头或参数。
 * 只要客户端能影响租户判定，隔离就形同虚设。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TenantResolvingFilter extends OncePerRequestFilter {

    /** 凭证头名称。 */
    public static final String API_KEY_HEADER = "X-API-Key";

    private final TenantProperties tenantProperties;
    private final ObjectMapper objectMapper;

    public TenantResolvingFilter(TenantProperties tenantProperties, ObjectMapper objectMapper) {
        this.tenantProperties = tenantProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (isPublicEndpoint(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String apiKey = request.getHeader(API_KEY_HEADER);
        String tenantId = apiKey == null ? null : tenantProperties.getApiKeys().get(apiKey);
        if (tenantId == null) {
            writeUnauthorized(response);
            return;
        }

        TenantContext.set(new TenantId(tenantId));
        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * 健康与指标端点必须免鉴权：否则编排系统的探活会被 401 打死，故障时反倒看不到指标。
     */
    private static boolean isPublicEndpoint(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/healthz") || path.equals("/ready") || path.equals("/metrics");
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(ErrorCode.UNAUTHORIZED.httpStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        String requestId = response.getHeader(RequestIdFilter.REQUEST_ID_HEADER);
        ErrorResponse body = ErrorResponse.of(ErrorCode.UNAUTHORIZED,
                "missing or unknown api key", requestId == null ? "" : requestId);
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
