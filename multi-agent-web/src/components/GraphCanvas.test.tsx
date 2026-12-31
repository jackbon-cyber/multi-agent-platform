// d:\myproject\multi-agent-platform\multi-agent-web\src\components\GraphCanvas.test.tsx
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { GraphCanvas, approvedGraph } from "./GraphCanvas";
import type { GraphCandidate } from "../api/types";

const cand = (patch: Partial<GraphCandidate>): GraphCandidate => ({
  id: "c1", taskId: "t1", chunkId: "k1", kind: "ENTITY", entityName: "X200", entityType: "DEVICE",
  sourceName: "", targetName: "", relationType: "", evidenceId: "E1", verdict: "APPROVED", reasons: [], createdAt: "t", ...patch,
});

describe("GraphCanvas", () => {
  it("只渲染已批准节点与带标签关系边", () => {
    const cands = [
      cand({ kind: "RELATION", entityName: "", sourceName: "电源", targetName: "浪涌保护器", relationType: "连接" }),
      cand({ id: "c2", entityName: "未批准实体", verdict: "PENDING" }),
    ];
    const g = approvedGraph(cands);
    expect(new Set(g.nodes.map((n) => n.id))).toEqual(new Set(["电源", "浪涌保护器"]));
    expect(g.edges).toEqual([{ source: "电源", target: "浪涌保护器", label: "连接" }]);
    render(<GraphCanvas candidates={cands} communities={{ "电源": "A", "浪涌保护器": "A" }} />);
    expect(screen.getByTestId("graph-canvas")).toBeInTheDocument();
    expect(screen.getByText("连接")).toBeInTheDocument();
    expect(screen.queryByText(/未批准实体/)).not.toBeInTheDocument();
  });
  it("无已批准图谱时显示空状态", () => {
    render(<GraphCanvas candidates={[]} communities={{}} />);
    expect(screen.getByTestId("graph-empty")).toBeInTheDocument();
  });
});
