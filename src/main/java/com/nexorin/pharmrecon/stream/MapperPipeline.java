package com.nexorin.pharmrecon.stream;

import com.nexorin.pharmrecon.source.SourceSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 映射链：逐级 runningFold（列角色 → 归一字段 → 单位归一 → 类型归一），
 * 每级产出一条 Change（source_column / target_field / reason）。
 *
 * <p>对照参考实现 airbyte-cdk legacy-task-loader/MapperPipeline.kt 的 runningFold 与 Change 语义：
 * 折叠过程可回指——给一个内部字段，能还原它经历了哪几级、来自哪一列。
 */
public final class MapperPipeline {

    private final List<Change> changes = new ArrayList<>();

    public MapperPipeline() {
    }

    /** 折叠某一级：把一批字段变更追加进链 */
    public MapperPipeline fold(String stage, Map<String, String> sourceColumnByField,
                               Map<String, String> reasonByField) {
        for (Map.Entry<String, String> e : sourceColumnByField.entrySet()) {
            String field = e.getKey();
            String sourceColumn = e.getValue();
            String reason = reasonByField.getOrDefault(field, "列角色归一");
            changes.add(new Change(stage, sourceColumn, field, reason));
        }
        return this;
    }

    /** 从列角色声明构建完整映射链（列角色 → 内部字段） */
    public static MapperPipeline fromSpec(SourceSpec spec) {
        MapperPipeline pipeline = new MapperPipeline();
        Map<String, String> colByField = new LinkedHashMap<>();
        Map<String, String> reasonByField = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : spec.columns.entrySet()) {
            colByField.put(e.getKey(), e.getValue());
            reasonByField.put(e.getKey(), "声明列角色 '" + e.getKey() + "'");
        }
        return pipeline.fold("列角色→归一字段", colByField, reasonByField);
    }

    /** 给一个内部字段，回指它来自哪一列（链中最后一条以它为目标的 Change） */
    public String sourceColumnOf(String field) {
        String found = null;
        for (Change c : changes) {
            if (field.equals(c.targetField())) {
                found = c.sourceColumn();
            }
        }
        return found;
    }

    /** 给一个内部字段，还原它的整条变更链 */
    public List<Change> chainOf(String field) {
        List<Change> chain = new ArrayList<>();
        for (Change c : changes) {
            if (field.equals(c.targetField())) {
                chain.add(c);
            }
        }
        return chain;
    }

    public List<Change> changes() {
        return List.copyOf(changes);
    }
}
