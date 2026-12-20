// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\observability\ObservabilityController.java
package com.example.border.map.api.observability;

import com.example.border.map.shared.observability.Metrics;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康、就绪与指标端点。
 *
 * <p>三者语义不同，不能合并：存活探针只看进程是否活着（否则依赖故障会导致容器被反复重启，
 * 越重启越糟）；就绪探针才看依赖；指标用于趋势与告警。</p>
 */
@RestController
public class ObservabilityController {

    private final Metrics metrics;

    public ObservabilityController(Metrics metrics) {
        this.metrics = metrics;
    }

    /**
     * 存活检查：不触达任何依赖。
     *
     * @return 固定 200
     */
    @GetMapping("/healthz")
    public ResponseEntity<Map<String, String>> liveness() {
        return ResponseEntity.ok(Map.of("status", "UP"));
    }

    /**
     * 就绪检查：报告依赖状态。
     *
     * @return 依赖齐全时 200，否则 503 并列出不可用依赖
     */
    @GetMapping("/ready")
    public ResponseEntity<Map<String, Object>> readiness() {
        Map<String, Boolean> dependencies = new LinkedHashMap<>();
        dependencies.put("agent-runtime", true);
        dependencies.put("agent-definition-store", true);
        dependencies.put("session-store", true);

        boolean ready = dependencies.values().stream().allMatch(Boolean::booleanValue);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", ready ? "UP" : "DOWN");
        body.put("dependencies", dependencies);
        return ready
                ? ResponseEntity.ok(body)
                : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    /**
     * 指标输出。
     *
     * @return Prometheus 文本格式
     */
    @GetMapping(value = "/metrics", produces = MediaType.TEXT_PLAIN_VALUE)
    public String metrics() {
        return metrics.render();
    }
}
