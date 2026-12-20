// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\session\SessionEvent.java
package com.example.border.map.domain.session;

import java.time.Instant;

/**
 * 会话事件。
 *
 * <p>事件按序号追加，不修改、不删除：会话历史是可回放的账本，
 * 而不是可覆盖的状态表。</p>
 *
 * @param sequence    单调递增序号
 * @param type        事件类型
 * @param content     事件内容
 * @param createdAt   发生时间
 */
public record SessionEvent(long sequence, SessionEventType type, String content, Instant createdAt) {
}
