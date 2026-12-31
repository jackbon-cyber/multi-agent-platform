// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\domain\research\ResearchTask.java
package com.example.border.map.domain.research;

import com.example.border.map.domain.shared.TenantId;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 长任务聚合（G4 Harness）。任务状态与 Worker 活跃状态分开管理：
 * leaseOwner + heartbeatAt 构成租约，状态为 RUNNING 但心跳过期即视为可恢复。
 * appliedSteps 是幂等键集合：恢复执行时已完成的副作用步骤不重复。
 */
public final class ResearchTask {

    /** 任务状态。 */
    public enum TaskStatus {
        PENDING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED
    }

    private final String taskId;
    private final TenantId tenantId;
    private final String question;
    private TaskStatus status;
    private String currentStep;
    private String leaseOwner;
    private Instant heartbeatAt;
    private final Set<String> appliedSteps;
    private final Instant createdAt;
    private Instant updatedAt;

    /**
     * 构造新任务（PENDING，无租约）。
     *
     * @param taskId    任务标识
     * @param tenantId  租户
     * @param question  研究问题
     * @param createdAt 创建时间
     */
    public ResearchTask(String taskId, TenantId tenantId, String question, Instant createdAt) {
        this.taskId = Objects.requireNonNull(taskId, "taskId");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.question = Objects.requireNonNull(question, "question");
        this.status = TaskStatus.PENDING;
        this.currentStep = "";
        this.leaseOwner = null;
        this.heartbeatAt = null;
        this.appliedSteps = new LinkedHashSet<>();
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = createdAt;
    }

    /** 全参构造（仓储重建用）。 */
    public ResearchTask(String taskId, TenantId tenantId, String question, TaskStatus status,
                        String currentStep, String leaseOwner, Instant heartbeatAt,
                        Set<String> appliedSteps, Instant createdAt, Instant updatedAt) {
        this.taskId = Objects.requireNonNull(taskId, "taskId");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.question = Objects.requireNonNull(question, "question");
        this.status = Objects.requireNonNull(status, "status");
        this.currentStep = currentStep == null ? "" : currentStep;
        this.leaseOwner = leaseOwner;
        this.heartbeatAt = heartbeatAt;
        this.appliedSteps = new LinkedHashSet<>(appliedSteps == null ? Set.<String>of() : appliedSteps);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /** 是否终态：终态任务的取消等操作是幂等空操作。 */
    public boolean terminal() {
        return status == TaskStatus.COMPLETED || status == TaskStatus.FAILED || status == TaskStatus.CANCELLED;
    }

    /**
     * 租约是否过期：心跳距 now 超过 TTL 且非终态即视为可被其他 Worker 接管。
     *
     * @param now 当前时刻
     * @param ttl 租约时长
     */
    public boolean leaseStale(Instant now, java.time.Duration ttl) {
        return !terminal() && (leaseOwner == null || heartbeatAt == null
                || heartbeatAt.plus(ttl).isBefore(now));
    }

    /**
     * 标记步骤已应用（幂等）：已应用过返回 false，恢复执行据此跳过副作用。
     *
     * @param stepKey 步骤幂等键
     * @return 首次应用返回 true
     */
    public boolean markStepApplied(String stepKey) {
        return appliedSteps.add(stepKey);
    }

    public String taskId() { return taskId; }
    public TenantId tenantId() { return tenantId; }
    public String question() { return question; }
    public TaskStatus status() { return status; }
    public void setStatus(TaskStatus status) { this.status = status; }
    public String currentStep() { return currentStep; }
    public void setCurrentStep(String step) { this.currentStep = step == null ? "" : step; }
    public String leaseOwner() { return leaseOwner; }
    public void setLeaseOwner(String owner) { this.leaseOwner = owner; }
    public Instant heartbeatAt() { return heartbeatAt; }
    public void setHeartbeatAt(Instant at) { this.heartbeatAt = at; }
    public Set<String> appliedSteps() { return Set.copyOf(appliedSteps); }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant at) { this.updatedAt = at; }
}
