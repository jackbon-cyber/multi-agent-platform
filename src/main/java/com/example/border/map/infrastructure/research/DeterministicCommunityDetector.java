// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\DeterministicCommunityDetector.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 确定性社区发现（标签传播）：节点按字典序处理、平局取最小标签，
 * 同输入必同输出（seed 仅作兼容参数记录）。真实 Louvain 可替换此端口实现。
 */
public class DeterministicCommunityDetector implements Ports.CommunityDetector {

    private static final int MAX_ROUNDS = 20;

    @Override
    public Map<String, String> detect(List<String[]> edges, long seed) {
        Map<String, List<String>> neighbors = new TreeMap<>();
        for (String[] edge : edges) {
            if (edge == null || edge.length < 2) {
                continue;
            }
            neighbors.computeIfAbsent(edge[0], k -> new ArrayList<>()).add(edge[1]);
            neighbors.computeIfAbsent(edge[1], k -> new ArrayList<>()).add(edge[0]);
        }
        Map<String, String> labels = new TreeMap<>();
        for (String node : neighbors.keySet()) {
            labels.put(node, node);
        }
        for (int round = 0; round < MAX_ROUNDS; round++) {
            Map<String, String> next = new TreeMap<>(labels);
            boolean changed = false;
            for (Map.Entry<String, List<String>> entry : neighbors.entrySet()) {
                Map<String, Integer> votes = new HashMap<>();
                for (String neighbor : entry.getValue()) {
                    votes.merge(labels.get(neighbor), 1, Integer::sum);
                }
                String best = null;
                int bestCount = -1;
                List<String> candidates = new ArrayList<>(votes.keySet());
                Collections.sort(candidates);
                for (String candidate : candidates) {
                    int count = votes.get(candidate);
                    if (count > bestCount) {
                        bestCount = count;
                        best = candidate;
                    }
                }
                if (best != null && !best.equals(labels.get(entry.getKey()))) {
                    next.put(entry.getKey(), best);
                    changed = true;
                }
            }
            labels = next;
            if (!changed) {
                break;
            }
        }
        return new LinkedHashMap<>(labels);
    }
}
