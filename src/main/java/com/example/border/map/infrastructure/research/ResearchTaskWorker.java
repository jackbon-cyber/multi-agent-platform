// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\ResearchTaskWorker.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.error.PlatformException;
import com.example.border.map.application.research.ResearchService;
import com.example.border.map.domain.research.ResearchStore;
import com.example.border.map.domain.research.ResearchTask;
import com.example.border.map.domain.research.ResearchTask.TaskStatus;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 后台研究任务 Worker：轮询持久化任务，沿用既有租约/心跳/幂等键协议执行
 * search → extract 两步，暂停/取消在步骤边界生效，失败记录为 FAILED。
 * 仅当 map.graph-harness.worker.enabled=true 时由配置类装配。
 */
public final class ResearchTaskWorker {

    private static final Logger LOG = LoggerFactory.getLogger(ResearchTaskWorker.class);
    private static final String OWNER = "research-worker-1";

    private final ResearchStore store;
    private final ResearchService service;
    private final Clock clock;

    public ResearchTaskWorker(ResearchStore store, ResearchService service, Clock clock) {
        this.store = store;
        this.service = service;
        this.clock = clock;
    }

    /** 定时轮询入口；fixedDelay 避免慢任务堆积重入。 */
    @Scheduled(fixedDelayString = "${map.graph-harness.worker.poll-delay-ms:3000}")
    public void poll() {
        runOnce();
    }

    /** 执行一轮：依次处理全部未终结任务。返回实际完成领取的任务数（测试用）。 */
    public int runOnce() {
        int claimed = 0;
        for (ResearchTask pending : store.listPendingTasks()) {
            if (execute(pending)) {
                claimed++;
            }
        }
        return claimed;
    }

    /** 领取并执行单个任务；领取失败（他人租约未过期）返回 false。 */
    public boolean execute(ResearchTask pending) {
        var tenantId = pending.tenantId();
        if (!service.claimTask(tenantId, pending.taskId(), OWNER)) {
            return false;
        }
        ResearchTask task = service.getTask(tenantId, pending.taskId());
        try {
            task.setCurrentStep("search");
            store.saveTask(task);
            if (!applyStep(task, "search:" + task.taskId())) {
                return true;
            }
            service.search(tenantId, task.question(), 5);
            if (!stillRunning(task)) {
                return true;
            }
            task.setCurrentStep("extract");
            store.saveTask(task);
            if (!applyStep(task, "extract:" + task.taskId())) {
                return true;
            }
            service.extract(tenantId, task.taskId());
            if (!stillRunning(task)) {
                return true;
            }
            task.setStatus(TaskStatus.COMPLETED);
            task.setCurrentStep("");
            store.saveTask(task);
            return true;
        } catch (RuntimeException failure) {
            ResearchTask current = service.getTask(tenantId, pending.taskId());
            if (!current.terminal() && current.status() != TaskStatus.PAUSED
                    && current.status() != TaskStatus.CANCELLED) {
                current.setStatus(TaskStatus.FAILED);
                store.saveTask(current);
            }
            LOG.warn("research task {} failed at step {}: {}", task.taskId(), task.currentStep(),
                    failure.getMessage());
            return true;
        }
    }

    private boolean applyStep(ResearchTask task, String stepKey) {
        boolean first = service.applyStep(task.tenantId(), task.taskId(), OWNER, stepKey);
        service.heartbeat(task.tenantId(), task.taskId(), OWNER);
        return first;
    }

    private boolean stillRunning(ResearchTask task) {
        ResearchTask current = service.getTask(task.tenantId(), task.taskId());
        task.setStatus(current.status());
        return current.status() == TaskStatus.RUNNING;
    }
}
