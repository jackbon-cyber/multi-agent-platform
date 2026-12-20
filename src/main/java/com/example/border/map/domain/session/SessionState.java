// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\session\SessionState.java
package com.example.border.map.domain.session;

/**
 * 会话状态。
 *
 * <p>用枚举而不是布尔字段（如 {@code isTerminated}）：状态还会增加（例如暂停、失败），
 * 布尔字段每加一个状态都要改所有调用方。</p>
 */
public enum SessionState {

    /** 可以执行轮次。 */
    ACTIVE,

    /** 已终止，不再接受轮次。 */
    TERMINATED
}
