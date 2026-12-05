package com.nexorin.pharmrecon.source;

import com.nexorin.pharmrecon.stream.Message.FailureClass;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 字段目录 Catalog：列名 → 角色 → 内部字段 → 推断类型。
 * 支持从样本行反推（discover）再与来源声明合成，并 diff 出"哪一列被改名"。
 *
 * <p>语义对照参考实现 airbyte schema_generator/infer_schemas.py 与 configure_catalog.py：
 * 从样本反推 schema 再与声明合成，列名对不上报错到列名。
 */
public final class Catalog {

    /** 一列的结构化描述 */
    public record Column(String name, String role, String internalField, String inferredType) {
    }

    private final Map<String, Column> columns = new LinkedHashMap<>();

    public Catalog() {
    }

    public Catalog(List<Column> cols) {
        for (Column c : cols) {
            columns.put(c.name(), c);
        }
    }

    /** 从样本行（表头 + 若干数据行）反推列名与推断类型 */
    public static Catalog discover(List<String> headers, List<Map<String, String>> sampleRows) {
        List<Column> cols = new ArrayList<>();
        for (String h : headers) {
            String type = inferType(h, sampleRows);
            cols.add(new Column(h, "", "", type));
        }
        return new Catalog(cols);
    }

    private static String inferType(String header, List<Map<String, String>> rows) {
        String lower = header.toLowerCase();
        if (lower.contains("日期") || lower.contains("时间") || lower.contains("date") || lower.contains("time")) {
            return "date";
        }
        if (lower.contains("数量") || lower.contains("金额") || lower.contains("单价") || lower.contains("qty") || lower.contains("amount")) {
            return "number";
        }
        for (Map<String, String> row : rows) {
            String v = row.get(header);
            if (v == null || v.isBlank()) {
                continue;
            }
            if (isNumber(v)) {
                return "number";
            }
            return "text";
        }
        return "empty";
    }

    private static boolean isNumber(String v) {
        try {
            new java.math.BigDecimal(v.replace(",", "").trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** 与来源声明合成：声明的角色名 → 样本列名；声明有样本无 / 样本有声明无记为冲突 */
    public Synthesis synthesize(SourceSpec spec) {
        Map<String, Column> merged = new LinkedHashMap<>();
        List<String> conflicts = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> e : spec.columns.entrySet()) {
            String role = e.getKey();
            String declaredName = e.getValue();
            Column sample = columns.get(declaredName);
            if (sample == null) {
                missing.add(declaredName);
                conflicts.add("声明有而样本无：" + declaredName + "（角色 " + role + "）");
                continue;
            }
            merged.put(declaredName, new Column(declaredName, role, role, sample.inferredType()));
        }
        for (Map.Entry<String, Column> e : columns.entrySet()) {
            if (!merged.containsKey(e.getKey())) {
                conflicts.add("样本有而声明无：" + e.getKey());
            }
        }
        return new Synthesis(new Catalog(new ArrayList<>(merged.values())), conflicts, missing);
    }

    /** 声明要求的列角色在样本里找不到 → 报 schema_mismatch 并点名缺哪一列 */
    public void requireRoles(SourceSpec spec) {
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> e : spec.columns.entrySet()) {
            if (!columns.containsKey(e.getValue())) {
                missing.add(e.getValue());
            }
        }
        if (!missing.isEmpty()) {
            throw new CatalogException(FailureClass.schema_mismatch,
                    "样本缺少声明要求的列：" + String.join("、", missing));
        }
    }

    public List<Column> columns() {
        return List.copyOf(columns.values());
    }

    public Column get(String name) {
        return columns.get(name);
    }

    /** 合成结果 */
    public record Synthesis(Catalog catalog, List<String> conflicts, List<String> missing) {
    }

    /** 目录异常：失败分类沿用全局五类 */
    public static class CatalogException extends RuntimeException {
        private final FailureClass failureClass;

        public CatalogException(FailureClass failureClass, String message) {
            super(message);
            this.failureClass = failureClass;
        }

        public FailureClass failureClass() {
            return failureClass;
        }
    }
}
