package com.nexorin.pharmrecon.rules;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 规则版本化：版本号 / 生效业务日期 / 变更条目（规则号、变更前后算子与阈值）/
 * 变更原因（依据文件 + 文号 + 条款）。支持按新版本对历史业务日期重算，输出前后差异。
 */
public final class RuleVersion {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RuleRow {
        public String ruleId;
        public String basis;
        public String operator;
        public String decidability;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Change {
        public String ruleId;
        public String beforeOperator;
        public String afterOperator;
        public String beforeThreshold;
        public String afterThreshold;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Doc {
        public String version;
        public String effectiveBusinessDate;
        public String changeReason;
        public List<RuleRow> rules = new ArrayList<>();
        public List<Change> changes = new ArrayList<>();
    }

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

    private final Doc doc;

    public RuleVersion(Doc doc) {
        this.doc = doc;
    }

    public static RuleVersion load(Path file) {
        try {
            return new RuleVersion(MAPPER.readValue(Files.readAllBytes(file), Doc.class));
        } catch (IOException e) {
            throw new IllegalArgumentException("规则版本文件读取失败：" + file + "（" + e.getMessage() + "）", e);
        }
    }

    public String version() {
        return doc.version;
    }

    public String effectiveBusinessDate() {
        return doc.effectiveBusinessDate;
    }

    public String changeReason() {
        return doc.changeReason;
    }

    public List<RuleRow> rules() {
        return doc.rules;
    }

    /** 改版重算：比较新旧两版的变更条目，产出前后差异清单（不改写原始导出包） */
    public List<String> recomputeDiff(RuleVersion previous) {
        List<String> diffs = new ArrayList<>();
        for (Change c : doc.changes) {
            diffs.add("规则 " + c.ruleId + "：算子 " + c.beforeOperator + " → " + c.afterOperator
                    + "；阈值 " + c.beforeThreshold + " → " + c.afterThreshold);
        }
        if (diffs.isEmpty()) {
            for (RuleRow r : doc.rules) {
                RuleRow old = find(previous, r.ruleId);
                if (old == null || !java.util.Objects.equals(old.operator, r.operator)) {
                    diffs.add("规则 " + r.ruleId + "：算子 " + (old == null ? "（无）" : old.operator)
                            + " → " + r.operator);
                }
            }
        }
        return diffs;
    }

    private static RuleRow find(RuleVersion v, String ruleId) {
        if (v == null) {
            return null;
        }
        for (RuleRow r : v.rules()) {
            if (ruleId.equals(r.ruleId)) {
                return r;
            }
        }
        return null;
    }
}
