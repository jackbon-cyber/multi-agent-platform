// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\api\error\ErrorCodeContractTest.java
package com.example.border.map.api.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.border.map.shared.error.ErrorCode;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 错误码契约测试。
 *
 * <p>错误码是客户端分支的依据，删改或改名都是破坏性变更。
 * 这里把集合钉死：新增码必须显式更新本测试与文档，不能悄悄发生。</p>
 */
@DisplayName("错误码契约")
class ErrorCodeContractTest {

    @Test
    @DisplayName("错误码集合固定且每个都有 HTTP 状态")
    void errorCodeSetIsFixed() {
        List<String> names = Arrays.stream(ErrorCode.values()).map(Enum::name).toList();

        assertThat(names).containsExactlyInAnyOrder(
                "VALIDATION_FAILED",
                "UNAUTHORIZED",
                "AGENT_NOT_FOUND",
                "SESSION_NOT_FOUND",
                "DUPLICATE_AGENT_NAME",
                "SESSION_BUSY",
                "SESSION_TERMINATED",
                "IDEMPOTENCY_KEY_REUSED",
                "CAPABILITY_NOT_ENABLED",
                "RESEARCH_DOCUMENT_NOT_FOUND",
                "EVIDENCE_NOT_FOUND",
                "RESEARCH_TASK_NOT_FOUND",
                "REPORT_NOT_FOUND",
                "GRAPH_CANDIDATE_NOT_FOUND",
                "RESEARCH_TASK_BUSY",
                "RUNTIME_EXECUTION_FAILED",
                "INTERNAL_ERROR");

        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.httpStatus()).as("每个错误码都必须映射到 HTTP 状态").isBetween(400, 599);
        }
    }

    @Test
    @DisplayName("跨租户访问复用 NOT_FOUND，不引入 FORBIDDEN")
    void crossTenantUsesNotFound() {
        assertThat(Arrays.stream(ErrorCode.values()).map(Enum::name))
                .as("泄露资源存在性的 FORBIDDEN 码不应出现在租户隔离路径上")
                .doesNotContain("FORBIDDEN");
        assertThat(ErrorCode.AGENT_NOT_FOUND.httpStatus()).isEqualTo(404);
        assertThat(ErrorCode.SESSION_NOT_FOUND.httpStatus()).isEqualTo(404);
    }

    @Test
    @DisplayName("运行时执行失败映射为 500")
    void runtimeExecutionFailureIsServerError() {
        assertThat(ErrorCode.RUNTIME_EXECUTION_FAILED.httpStatus()).isEqualTo(500);
    }
}
