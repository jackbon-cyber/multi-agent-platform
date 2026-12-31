// d:\myproject\multi-agent-platform\multi-agent-web\src\components\GraphCanvas.tsx
import { useMemo } from "react";
import type { GraphCandidate } from "../api/types";

export interface GraphEdge { source: string; target: string; label: string; }
export interface GraphNode { id: string; community?: string; }

const COLORS = ["#1677ff", "#52c41a", "#fa8c16", "#722ed1", "#eb2f96", "#13c2c2"];

export function approvedGraph(candidates: GraphCandidate[]): { nodes: GraphNode[]; edges: GraphEdge[] } {
  const nodeIds = new Set<string>();
  const edges: GraphEdge[] = [];
  for (const c of candidates) {
    if (c.verdict !== "APPROVED") continue;
    if (c.kind === "ENTITY" && c.entityName) nodeIds.add(c.entityName);
    if (c.kind === "RELATION" && c.sourceName && c.targetName) {
      nodeIds.add(c.sourceName); nodeIds.add(c.targetName);
      edges.push({ source: c.sourceName, target: c.targetName, label: c.relationType || "" });
    }
  }
  return { nodes: [...nodeIds].sort().map((id) => ({ id })), edges };
}

/** 确定性 SVG 图谱：节点按字典序圆周布局，颜色按社区哈希，无随机/计时依赖。 */
export function GraphCanvas({ candidates, communities, onNodeClick }: {
  candidates: GraphCandidate[]; communities: Record<string, string>; onNodeClick?: (id: string) => void;
}) {
  const { nodes, edges } = useMemo(() => {
    const g = approvedGraph(candidates);
    return { nodes: g.nodes.map((n) => ({ ...n, community: communities[n.id] })), edges: g.edges };
  }, [candidates, communities]);
  if (nodes.length === 0) return <div data-testid="graph-empty">暂无已批准图谱</div>;
  const W = 640, H = 360, cx = W / 2, cy = H / 2, r = Math.min(W, H) / 2 - 56;
  const pos = new Map(nodes.map((n, i) => {
    const a = (2 * Math.PI * i) / Math.max(1, nodes.length) - Math.PI / 2;
    return [n.id, { x: cx + r * Math.cos(a), y: cy + r * Math.sin(a) }];
  }));
  const colorOf = (community?: string) => {
    if (!community) return COLORS[0];
    let h = 0; for (const ch of community) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
    return COLORS[h % COLORS.length];
  };
  return (
    <svg data-testid="graph-canvas" width="100%" viewBox={`0 0 ${W} ${H}`} role="img" aria-label="知识图谱">
      {edges.map((e, i) => {
        const a = pos.get(e.source)!; const b = pos.get(e.target)!;
        return (
          <g key={`${e.source}->${e.target}:${i}`}>
            <line x1={a.x} y1={a.y} x2={b.x} y2={b.y} stroke="#999" strokeWidth="1.5" />
            <text x={(a.x + b.x) / 2} y={(a.y + b.y) / 2 - 4} fontSize="11" textAnchor="middle" fill="#666">{e.label}</text>
          </g>
        );
      })}
      {nodes.map((n) => {
        const p = pos.get(n.id)!;
        return (
          <g key={n.id} onClick={() => onNodeClick?.(n.id)} style={{ cursor: onNodeClick ? "pointer" : "default" }}>
            <circle cx={p.x} cy={p.y} r="22" fill={colorOf(n.community)} />
            <text x={p.x} y={p.y + 4} fontSize="10" textAnchor="middle" fill="#fff">{n.id.length > 8 ? n.id.slice(0, 8) + "…" : n.id}</text>
            <title>{n.id}{n.community ? ` · C${n.community}` : ""}</title>
          </g>
        );
      })}
    </svg>
  );
}
