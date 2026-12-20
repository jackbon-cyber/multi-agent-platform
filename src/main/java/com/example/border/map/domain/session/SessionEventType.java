// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\session\SessionEventType.java
package com.example.border.map.domain.session;

/**
 * 会话事件类型。
 *
 * <p>固定的枚举集合，客户端按类型渲染；新增类型属于契约变更，需要同步文档。</p>
 */
public enum SessionEventType {

    /** 用户输入。 */
    USER_MESSAGE,

    /** 智能体回复。 */
    ASSISTANT_MESSAGE,

    /** 会话被创建。 */
    SESSION_CREATED,

    /** 会话被终止。 */
    SESSION_TERMINATED
}
