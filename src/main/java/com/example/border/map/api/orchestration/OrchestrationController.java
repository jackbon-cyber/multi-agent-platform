// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\orchestration\OrchestrationController.java
package com.example.border.map.api.orchestration;

import com.example.border.map.application.orchestration.OrchestrationService;
import com.example.border.map.application.tenant.TenantContext;
import com.example.border.map.domain.orchestration.OrchestrationRequest;
import com.example.border.map.domain.orchestration.OrchestrationRun;
import com.example.border.map.domain.orchestration.StrategyId;
import com.example.border.map.domain.orchestration.SubTaskOutcome;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 编排运行与策略目录端点。 */
@RestController
public class OrchestrationController {

    private final OrchestrationService orchestrationService;

    public OrchestrationController(OrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    /**
     * 在指定会话上执行一次编排运行。
     *
     * @param sessionId 会话标识
     * @param request   运行请求
     * @return 运行聚合
     */
    @PostMapping("/api/v1/sessions/{sessionId}/orchestration/runs")
    public RunResponse run(@PathVariable String sessionId, @Valid @RequestBody RunRequest request) {
        OrchestrationRun run = orchestrationService.run(new OrchestrationRequest(
                TenantContext.require(), sessionId, request.definitionId(), request.versionNumber(),
                request.strategy(), request.input()));
        return toResponse(run);
    }

    /**
     * 列出可用策略标识。
     *
     * @return 策略目录
     */
    @GetMapping("/api/v1/orchestration/strategies")
    public StrategyListResponse strategies() {
        return new StrategyListResponse(Arrays.stream(StrategyId.values()).map(Enum::name).toList());
    }

    /** 查询运行的状态与聚合结果。 */
    @GetMapping("/api/v1/orchestration/runs/{runId}")
    public RunResponse getRun(@PathVariable String runId) {
        return toResponse(orchestrationService.findRun(TenantContext.require(), runId));
    }

    /** 取消运行；已完成运行的取消是幂等空操作。 */
    @PostMapping("/api/v1/orchestration/runs/{runId}/cancel")
    public RunResponse cancelRun(@PathVariable String runId) {
        return toResponse(orchestrationService.cancelRun(TenantContext.require(), runId));
    }

    private static RunResponse toResponse(OrchestrationRun run) {
        return new RunResponse(
                run.runId(), run.sessionId(), run.strategyId().name(), run.status().name(),
                run.outcomes().stream()
                        .map(outcome -> new SubTaskOutcomeDto(outcome.taskId(), outcome.output(),
                                outcome.timedOut(), outcome.cancelled()))
                        .toList(),
                run.aggregatedOutput(), run.createdAt());
    }

    /** 编排运行请求。 */
    public record RunRequest(
            @NotBlank String definitionId,
            @Min(1) int versionNumber,
            @NotNull StrategyId strategy,
            @NotBlank String input) {
    }

    /** 子任务结果 DTO。 */
    public record SubTaskOutcomeDto(
            String taskId, String output, boolean timedOut, boolean cancelled) {
    }

    /** 运行聚合响应。 */
    public record RunResponse(
            String runId, String sessionId, String strategy, String status,
            List<SubTaskOutcomeDto> outcomes, String aggregatedOutput, Instant createdAt) {
    }

    /** 策略目录响应。 */
    public record StrategyListResponse(List<String> strategies) {
    }
}
