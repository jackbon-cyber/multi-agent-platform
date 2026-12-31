// d:\myproject\multi-agent-platform\multi-agent-web\src\lib\taskStages.ts
import type { GraphCandidate, ResearchReport, ResearchTask } from "../api/types";

export type StageState = "done" | "current" | "todo";
export interface TaskStage { key: string; label: string; state: StageState; }

/** 五阶段仅由已持久化快照确定性推导，不触发任何模型/召回调用。 */
export function deriveStages(task: ResearchTask | null, candidates: GraphCandidate[], report: ResearchReport | null): TaskStage[] {
  const applied = new Set(task?.appliedSteps ?? []);
  const hasStep = (name: string) => applied.has(name) || applied.has(`${name}:${task?.taskId ?? ""}`);
  const planDone = !!task?.leaseOwner;
  const searchDone = !!task && hasStep("search");
  const extractDone = !!task && hasStep("extract");
  const reviewDone = candidates.some((c) => c.verdict === "APPROVED");
  const reportDone = report?.status === "VERIFIED";
  const flags = [
    { key: "plan", label: "规划", done: planDone },
    { key: "search", label: "检索", done: searchDone },
    { key: "extract", label: "抽取", done: extractDone },
    { key: "review", label: "审核", done: reviewDone },
    { key: "report", label: "报告", done: reportDone },
  ];
  let currentAssigned = false;
  return flags.map((f) => {
    if (f.done) return { key: f.key, label: f.label, state: "done" as StageState };
    if (!currentAssigned && task) { currentAssigned = true; return { key: f.key, label: f.label, state: "current" as StageState }; }
    return { key: f.key, label: f.label, state: "todo" as StageState };
  });
}
