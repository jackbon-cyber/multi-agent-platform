// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\observability\Metrics.java
package com.example.border.map.shared.observability;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.stereotype.Component;

/**
 * 极简指标登记表，输出 Prometheus 文本格式。
 *
 * <p>标签取值只能来自有限集合（路由模板、结果枚举），不接受用户输入：
 * 用智能体名做标签会让时间序列数量随用户数据无限膨胀，最终把监控系统打爆。
 * 延迟用固定桶，理由相同。</p>
 */
@Component
public class Metrics {

    private static final double[] LATENCY_BUCKETS_MILLIS = {5, 10, 25, 50, 100, 250, 500, 1000, 2500, 5000};

    private final Map<String, LongAdder> requestCounters = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> latencyBucketCounters = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> latencySums = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> latencyCounts = new ConcurrentHashMap<>();

    /**
     * 记录一次请求。
     *
     * @param route      路由模板（如 {@code /api/v1/agents/{id}}），不是真实路径
     * @param outcome    结果（成功/客户端错误/服务端错误）
     * @param method     HTTP 方法
     * @param elapsedMillis 耗时
     */
    public void recordRequest(String route, String outcome, String method, long elapsedMillis) {
        requestCounters.computeIfAbsent(requestKey(route, outcome, method), ignored -> new LongAdder()).increment();

        String latencyKey = route + "|" + method;
        latencySums.computeIfAbsent(latencyKey, ignored -> new LongAdder()).add(elapsedMillis);
        latencyCounts.computeIfAbsent(latencyKey, ignored -> new LongAdder()).increment();
        for (double bucket : LATENCY_BUCKETS_MILLIS) {
            if (elapsedMillis <= bucket) {
                latencyBucketCounters
                        .computeIfAbsent(latencyKey + "|" + bucket, ignored -> new LongAdder())
                        .increment();
            }
        }
    }

    /**
     * 渲染为 Prometheus 文本格式。
     *
     * @return 指标文本
     */
    public String render() {
        StringBuilder builder = new StringBuilder();
        builder.append("# HELP map_http_requests_total Total HTTP requests by route, method and outcome.\n");
        builder.append("# TYPE map_http_requests_total counter\n");
        requestCounters.forEach((key, adder) -> {
            String[] parts = key.split("\\|", -1);
            builder.append("map_http_requests_total{route=\"").append(parts[0])
                    .append("\",outcome=\"").append(parts[1])
                    .append("\",method=\"").append(parts[2]).append("\"} ")
                    .append(adder.sum()).append('\n');
        });

        builder.append("# HELP map_http_request_duration_millis HTTP request latency in milliseconds.\n");
        builder.append("# TYPE map_http_request_duration_millis histogram\n");
        List<String> latencyKeys = latencySums.keySet().stream().sorted().toList();
        for (String latencyKey : latencyKeys) {
            String[] parts = latencyKey.split("\\|", -1);
            for (double bucket : LATENCY_BUCKETS_MILLIS) {
                LongAdder bucketAdder = latencyBucketCounters.get(latencyKey + "|" + bucket);
                long value = bucketAdder == null ? 0 : bucketAdder.sum();
                builder.append("map_http_request_duration_millis_bucket{route=\"").append(parts[0])
                        .append("\",method=\"").append(parts[1])
                        .append("\",le=\"").append(formatBucket(bucket)).append("\"} ").append(value).append('\n');
            }
            long total = latencyCounts.get(latencyKey).sum();
            builder.append("map_http_request_duration_millis_bucket{route=\"").append(parts[0])
                    .append("\",method=\"").append(parts[1]).append("\",le=\"+Inf\"} ").append(total).append('\n');
            builder.append("map_http_request_duration_millis_sum{route=\"").append(parts[0])
                    .append("\",method=\"").append(parts[1]).append("\"} ")
                    .append(latencySums.get(latencyKey).sum()).append('\n');
            builder.append("map_http_request_duration_millis_count{route=\"").append(parts[0])
                    .append("\",method=\"").append(parts[1]).append("\"} ").append(total).append('\n');
        }
        return builder.toString();
    }

    private static String formatBucket(double bucket) {
        return bucket == Math.rint(bucket) ? String.valueOf((long) bucket) : String.valueOf(bucket);
    }

    private static String requestKey(String route, String outcome, String method) {
        return route + "|" + outcome + "|" + method;
    }
}
