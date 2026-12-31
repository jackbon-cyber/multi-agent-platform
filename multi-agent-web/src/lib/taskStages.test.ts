// d:\myproject\multi-agent-platform\multi-agent-web\src\lib\taskStages.test.ts
import { describe, expect, it } from "vitest";
import { deriveStages } from "./taskStages";
import type { GraphCandidate, ResearchTask } from "../api/types";

const task = (patch: Partial<ResearchTask>): ResearchTask => ({
  taskId: "t1", question: "q", status: "RUNNING", currentStep: "search", leaseOwner: "w",
  heartbeatAt: null, appliedSteps: [], createdAt: "t", updatedAt: "t", ...patch,
});
const cand = (verdict: string): GraphCandidate => ({
  id: "c1", taskId: "t1", chunkId: "k1", kind: "ENTITY", entityName: "X200", entityType: "DEVICE",
  sourceName: "", targetName: "", relationType: "", evidenceId: "E1", verdict, reasons: [], createdAt: "t",
});

describe("deriveStages", () => {
  it("未领取任务时规划为当前阶段其余待办", () => {
    const s = deriveStages(task({ leaseOwner: null }), [], null);
    expect(s.map((x) => x.key)).toEqual(["plan", "search", "extract", "review", "report"]);
    expect(s[0].state).toBe("current");
    expect(s[1].state).toBe("todo");
  });
  it("已应用步骤与审核/报告完成后逐项 done", () => {
    const s = deriveStages(task({ appliedSteps: ["search:t1", "extract:t1"] }), [cand("APPROVED")],
      { reportId: "r1", title: "t", status: "VERIFIED", verificationAttempts: 1, fields: [], errors: [], createdAt: "t", updatedAt: "t" });
    expect(s.every((x) => x.state === "done")).toBe(true);
  });
  it("仅检索完成时抽取为当前阶段", () => {
    const s = deriveStages(task({ appliedSteps: ["search:t1"] }), [], null);
    expect(s.find((x) => x.key === "search")?.state).toBe("done");
    expect(s.find((x) => x.key === "extract")?.state).toBe("current");
  });
});
