// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\SubTaskOutcome.java
package com.example.border.map.domain.orchestration;

/**
 * 子任务结果：任务标识、输出、是否超时、是否取消。
 *
 * @param taskId   上游派发返回的任务标识
 * @param output   子任务输出
 * @param timedOut 是否超时
 * @param cancelled 是否取消
 */
public record SubTaskOutcome(String taskId, String output, boolean timedOut, boolean cancelled) {
}
