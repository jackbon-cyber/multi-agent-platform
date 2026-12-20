// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\MetricsFilter.java
package com.example.border.map.api;

import com.example.border.map.shared.observability.Metrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 采集请求计数与延迟。
 *
 * <p>路由标签取 Spring 解析出的<b>路由模板</b>而不是真实 URI：
 * 真实 URI 里含资源 ID，会把指标基数变成"每创建一个资源就多一条时间序列"。</p>
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class MetricsFilter extends OncePerRequestFilter {

    private static final String OUTCOME_SUCCESS = "success";
    private static final String OUTCOME_CLIENT_ERROR = "client_error";
    private static final String OUTCOME_SERVER_ERROR = "server_error";
    private static final String UNMATCHED_ROUTE = "unmatched";

    private final Metrics metrics;

    public MetricsFilter(Metrics metrics) {
        this.metrics = metrics;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long startedAt = System.nanoTime();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;
            metrics.recordRequest(routeTemplate(request), outcomeOf(response.getStatus()),
                    request.getMethod(), elapsedMillis);
        }
    }

    private static String routeTemplate(HttpServletRequest request) {
        Object template = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return template == null ? UNMATCHED_ROUTE : template.toString();
    }

    private static String outcomeOf(int status) {
        if (status >= 500) {
            return OUTCOME_SERVER_ERROR;
        }
        if (status >= 400) {
            return OUTCOME_CLIENT_ERROR;
        }
        return OUTCOME_SUCCESS;
    }
}
