// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\orchestration\RunStatus.java
package com.example.border.map.domain.orchestration;

/** 编排运行的生命周期状态。 */
public enum RunStatus {

    /** 已创建，尚未派发子任务。 */
    CREATED,

    /** 子任务正在执行。 */
    RUNNING,

    /** 全部子任务完成且汇合成功。 */
    COMPLETED,

    /** 至少一个子任务失败或超时。 */
    FAILED,

    /** 运行被取消。 */
    CANCELLED
}
