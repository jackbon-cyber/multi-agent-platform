// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\session\TurnExecutor.java
package com.example.border.map.application.session;

/**
 * 执行一轮对话的端口。
 *
 * <p>上游 {@code AgentRuntime.invoke(...)} 的签名（agent、tenant、session、message）
 * 属于外部细节，这里把它收窄成本工程自己的语义，上游改签名时只影响适配类。</p>
 */
public interface TurnExecutor {

    /**
     * 执行一轮。
     *
     * @param request 轮次请求
     * @return 助手回复
     */
    TurnResult execute(TurnRequest request);

    /**
     * 轮次请求。
     *
     * @param tenantId      租户
     * @param definitionId  定义标识
     * @param versionNumber 绑定版本
     * @param sessionId     会话标识
     * @param message       用户消息
     */
    record TurnRequest(String tenantId, String definitionId, int versionNumber, String sessionId, String message) {
    }

    /**
     * 轮次结果。
     *
     * @param reply        助手回复
     * @param modelName    实际使用的模型名，便于排查
     */
    record TurnResult(String reply, String modelName) {
    }
}
