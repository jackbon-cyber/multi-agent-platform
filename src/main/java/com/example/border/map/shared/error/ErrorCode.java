// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\error\ErrorCode.java
package com.example.border.map.shared.error;

/**
 * 对外错误码白名单。
 *
 * <p>错误码是 API 契约的一部分，客户端按码分支处理。因此它是一个封闭枚举，
 * 而不是随手抛出的字符串：新增码必须同时更新文档与契约测试，避免"同一个问题不同端点返回不同码"。</p>
 */
public enum ErrorCode {

    /** 字段缺失、空白或格式非法。 */
    VALIDATION_FAILED(400),

    /** 缺少或无法解析调用方凭证。 */
    UNAUTHORIZED(401),

    /** 定义或版本不存在；跨租户访问也复用此码，避免泄露资源存在性。 */
    AGENT_NOT_FOUND(404),

    /** 会话不存在；跨租户访问同样复用。 */
    SESSION_NOT_FOUND(404),

    /** 同一租户内智能体定义重名。 */
    DUPLICATE_AGENT_NAME(409),

    /** 同一会话已有轮次在执行。 */
    SESSION_BUSY(409),

    /** 会话已终止，不能再执行轮次。 */
    SESSION_TERMINATED(409),

    /** 幂等键被复用于不同请求体。 */
    IDEMPOTENCY_KEY_REUSED(409),

    /** 可选能力（如语义上下文插件）在本部署中未启用。 */
    CAPABILITY_NOT_ENABLED(501),

    /** 研究文档不存在；跨租户访问同样复用此码。 */
    RESEARCH_DOCUMENT_NOT_FOUND(404),

    /** 证据编号不存在；跨租户访问同样复用此码。 */
    EVIDENCE_NOT_FOUND(404),

    /** 研究任务不存在；跨租户访问同样复用此码。 */
    RESEARCH_TASK_NOT_FOUND(404),

    /** 报告不存在；跨租户访问同样复用此码。 */
    REPORT_NOT_FOUND(404),

    /** 图谱候选不存在；跨租户访问同样复用此码。 */
    GRAPH_CANDIDATE_NOT_FOUND(404),

    /** 任务租约不属于调用方或任务被其他 Worker 占用。 */
    RESEARCH_TASK_BUSY(409),

    /** 上游运行时执行轮次失败（抛异常或返回 success=false）。 */
    RUNTIME_EXECUTION_FAILED(500),

    /** 未预期异常；响应中不包含任何内部细节。 */
    INTERNAL_ERROR(500);

    private final int httpStatus;

    ErrorCode(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    /**
     * 对应的 HTTP 状态码。
     *
     * @return 状态码
     */
    public int httpStatus() {
        return httpStatus;
    }
}
