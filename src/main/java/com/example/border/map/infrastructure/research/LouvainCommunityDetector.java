// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\infrastructure\research\LouvainCommunityDetector.java
package com.example.border.map.infrastructure.research;

import com.example.border.map.application.research.Ports;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 多层 Louvain 社区发现：局部移动最大化模块度，固定种子决定节点遍历顺序，
 * 同输入必同输出。有向多重边聚合为无向权重。
 */
public final class LouvainCommunityDetector implements Ports.CommunityDetector {

    private static final int MAX_PASSES = 20;
    private static final double MIN_GAIN = 1e-9;

    @Override
    public Map<String, String> detect(List<String[]> edges, long seed) {
        Map<String, Map<String, Double>> adjacency = buildWeightedGraph(edges);
        if (adjacency.isEmpty()) {
            return Map.of();
        }
        Map<String, String> partition = localMoving(adjacency, seed);
        return new LinkedHashMap<>(new TreeMap<>(partition));
    }

    static Map<String, Map<String, Double>> buildWeightedGraph(List<String[]> edges) {
        Map<String, Map<String, Double>> adjacency = new TreeMap<>();
        for (String[] edge : edges) {
            if (edge == null || edge.length < 2 || edge[0] == null || edge[1] == null) {
                continue;
            }
            adjacency.computeIfAbsent(edge[0], k -> new TreeMap<>());
            adjacency.computeIfAbsent(edge[1], k -> new TreeMap<>());
            if (edge[0].equals(edge[1])) {
                continue;
            }
            adjacency.get(edge[0]).merge(edge[1], 1.0, Double::sum);
            adjacency.get(edge[1]).merge(edge[0], 1.0, Double::sum);
        }
        return adjacency;
    }

    static Map<String, String> localMoving(Map<String, Map<String, Double>> adjacency, long seed) {
        List<String> nodes = new ArrayList<>(adjacency.keySet());
        Collections.shuffle(nodes, new java.util.Random(seed));
        Map<String, String> community = new LinkedHashMap<>();
        for (String node : nodes) {
            community.put(node, node);
        }
        double totalWeight = 0.0;
        Map<String, Double> degree = new HashMap<>();
        for (Map.Entry<String, Map<String, Double>> entry : adjacency.entrySet()) {
            double sum = entry.getValue().values().stream().mapToDouble(Double::doubleValue).sum();
            degree.put(entry.getKey(), sum);
            totalWeight += sum;
        }
        if (totalWeight == 0.0) {
            return community;
        }
        for (int pass = 0; pass < MAX_PASSES; pass++) {
            boolean moved = false;
            for (String node : nodes) {
                String current = community.get(node);
                Map<String, Double> weightsToCommunity = new HashMap<>();
                for (Map.Entry<String, Double> entry : adjacency.get(node).entrySet()) {
                    weightsToCommunity.merge(community.get(entry.getKey()), entry.getValue(), Double::sum);
                }
                Map<String, Double> communityDegree = new HashMap<>();
                for (Map.Entry<String, String> entry : community.entrySet()) {
                    communityDegree.merge(entry.getValue(), degree.get(entry.getKey()), Double::sum);
                }
                Set<String> candidates = new LinkedHashSet<>(weightsToCommunity.keySet());
                candidates.add(current);
                String best = current;
                double bestGain = 0.0;
                for (String candidate : candidates) {
                    double gain = modularityGain(node, current, candidate, weightsToCommunity,
                            communityDegree, degree, totalWeight);
                    if (gain > bestGain + MIN_GAIN) {
                        bestGain = gain;
                        best = candidate;
                    }
                }
                if (!best.equals(current)) {
                    community.put(node, best);
                    moved = true;
                }
            }
            if (!moved) {
                break;
            }
        }
        return community;
    }

    static double modularityGain(String node, String current, String target,
                                 Map<String, Double> weightsToCommunity,
                                 Map<String, Double> communityDegree,
                                 Map<String, Double> degree, double totalWeight) {
        double nodeDegree = degree.getOrDefault(node, 0.0);
        double gainTarget = weightsToCommunity.getOrDefault(target, 0.0)
                - communityDegree.getOrDefault(target, 0.0) * nodeDegree / totalWeight;
        double gainCurrent = weightsToCommunity.getOrDefault(current, 0.0)
                - (communityDegree.getOrDefault(current, 0.0) - nodeDegree) * nodeDegree / totalWeight;
        return gainTarget - gainCurrent;
    }
}
