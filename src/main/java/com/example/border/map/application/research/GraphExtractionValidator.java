// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\application\research\GraphExtractionValidator.java
package com.example.border.map.application.research;

import com.example.border.map.application.research.Ports.RawEntity;
import com.example.border.map.application.research.Ports.RawRelation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 三重校验：结构、端点、证据（G3）。大模型可提供候选，
 * 但最终能否入图必须由确定性程序判定，原因逐条返回供修正与审计。
 */
public final class GraphExtractionValidator {

    /**
     * 校验实体结构与证据绑定。
     *
     * @param entity     原始实体
     * @param evidenceId 绑定的证据标识
     * @return 失败原因列表，通过时为空
     */
    public List<String> validateEntity(RawEntity entity, String evidenceId) {
        List<String> reasons = new ArrayList<>();
        if (entity == null || entity.name() == null || entity.name().isBlank()) {
            reasons.add("structure: entity name is blank");
        }
        if (entity != null && (entity.type() == null || entity.type().isBlank())) {
            reasons.add("structure: entity type is blank");
        }
        if (evidenceId == null || evidenceId.isBlank()) {
            reasons.add("evidence: entity has no evidence binding");
        }
        return reasons;
    }

    /**
     * 校验关系结构、端点与证据绑定。
     *
     * @param relation     原始关系
     * @param entityNames  本轮抽出的实体名集合
     * @param evidenceId   证据标识
     * @return 失败原因列表，通过时为空
     */
    public List<String> validateRelation(RawRelation relation, Set<String> entityNames, String evidenceId) {
        List<String> reasons = new ArrayList<>();
        if (relation == null || blank(relation.source()) || blank(relation.target()) || blank(relation.type())) {
            reasons.add("structure: relation source/target/type is blank");
            return reasons;
        }
        Set<String> known = new HashSet<>();
        for (String name : entityNames) {
            known.add(name.toLowerCase(Locale.ROOT));
        }
        if (!known.contains(relation.source().trim().toLowerCase(Locale.ROOT))) {
            reasons.add("endpoint: source '" + relation.source() + "' not in extracted entities");
        }
        if (!known.contains(relation.target().trim().toLowerCase(Locale.ROOT))) {
            reasons.add("endpoint: target '" + relation.target() + "' not in extracted entities");
        }
        if (relation.source().trim().equalsIgnoreCase(relation.target().trim())) {
            reasons.add("endpoint: self-loop relation is not allowed");
        }
        if (evidenceId == null || evidenceId.isBlank()) {
            reasons.add("evidence: relation has no evidence binding");
        }
        return reasons;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
