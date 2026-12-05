package com.nexorin.pharmrecon.report;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 差异说明.md 生成器（id37）：按差异类型汇总、TOP 药品、待确认事项、人工结论空位。
 * 同时生成打印视图与封面（id40）——附加件，不影响主体四件套幂等性。
 * 不含患者可识别字段（数据本身只有 HMAC 序号）。
 */
public final class DifferenceNoteWriter {

    /** 生成差异说明.md，返回路径 */
    public static Path write(Path outDir, String businessDate, List<DiffRow> diffs,
                             List<UnmatchedWriter.Entry> unmatched) throws IOException {
        Files.createDirectories(outDir);
        Path note = outDir.resolve(ExportBundle.NOTE);
        StringBuilder sb = new StringBuilder();
        sb.append("# 药房差异处理单 · 差异说明（").append(businessDate).append("）\n\n");

        // 1. 按差异类型汇总
        sb.append("## 一、差异汇总\n\n");
        sb.append("| 差异类型 | 条数 | 占比 |\n|---|---:|---:|\n");
        Map<String, Long> byType = new LinkedHashMap<>();
        for (DiffRow d : diffs) {
            byType.merge(d.diffType, 1L, Long::sum);
        }
        int total = diffs.size();
        for (Map.Entry<String, Long> e : byType.entrySet()) {
            double pct = total == 0 ? 0 : (double) e.getValue() / total;
            sb.append("| ").append(e.getKey()).append(" | ").append(e.getValue())
                    .append(" | ").append(String.format("%.0f%%", pct * 100)).append(" |\n");
        }
        sb.append("| 合计 | ").append(total).append(" | 100% |\n\n");

        // 2. TOP 差异药品
        sb.append("## 二、TOP 差异药品\n\n");
        Map<String, List<DiffRow>> byDrug = new LinkedHashMap<>();
        for (DiffRow d : diffs) {
            byDrug.computeIfAbsent(d.drugText, k -> new ArrayList<>()).add(d);
        }
        List<Map.Entry<String, List<DiffRow>>> top = new ArrayList<>(byDrug.entrySet());
        top.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            var e = top.get(i);
            DiffRow sample = e.getValue().get(0);
            sb.append("- **").append(e.getKey()).append("**：").append(e.getValue().size())
                    .append(" 条；台账 ").append(sample.quantityLedger).append(" / 结算 ")
                    .append(sample.quantityVendor).append("；依据 ").append(sample.basisRule)
                    .append(" ").append(shortClause(sample.basisClause)).append("\n");
        }
        sb.append("\n");

        // 3. 待确认事项（按 need_from 聚合）
        sb.append("## 三、待确认事项\n\n");
        Map<String, Long> byFrom = new LinkedHashMap<>();
        for (UnmatchedWriter.Entry u : unmatched) {
            byFrom.merge(u.needFrom(), 1L, Long::sum);
        }
        for (Map.Entry<String, Long> e : byFrom.entrySet()) {
            sb.append("- 需 ").append(e.getKey()).append(" 确认：").append(e.getValue()).append(" 条\n");
        }
        sb.append("待确认合计 ").append(unmatched.size()).append(" 条（不计入硬差异统计）。\n\n");

        // 4. 依据可核对条目清单
        sb.append("## 四、依据可核对条目\n\n");
        for (DiffRow d : diffs) {
            BasisTrace t = BasisTrace.of(d);
            sb.append("- ").append(t.dereference()).append("\n");
        }
        sb.append("\n");

        // 5. 人工结论空位（不预填）
        sb.append("## 五、人工结论\n\n");
        sb.append("人工结论：______ 确认人：______ 日期：______\n");

        try (BufferedWriter w = Files.newBufferedWriter(note, StandardCharsets.UTF_8)) {
            w.write(sb.toString());
        }
        writePrintView(outDir, businessDate, diffs, unmatched);
        writeCover(outDir, businessDate, diffs, unmatched);
        return note;
    }

    /** 打印版 Markdown：每条差异一段 + 勾选框 + 手写结论留白 */
    private static void writePrintView(Path outDir, String businessDate, List<DiffRow> diffs,
                                       List<UnmatchedWriter.Entry> unmatched) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# 药房差异处理单 · 打印视图（").append(businessDate).append("）\n\n");
        List<DiffRow> sorted = new ArrayList<>(diffs);
        sorted.sort(Comparator.comparing(d -> d.diffId));
        for (DiffRow d : sorted) {
            sb.append("### ☐ ").append(d.diffId).append(" ").append(d.diffType).append(" · ").append(d.drugText).append("\n\n");
            sb.append("- 台账：").append(d.quantityLedger).append("；结算：").append(d.quantityVendor)
                    .append("；单位：").append(d.unit).append("；批号：").append(nz(d.batchNo)).append("\n");
            sb.append("- 依据：").append(d.basisRule).append(" ").append(d.basisClause).append("\n");
            sb.append("- 来源：").append(d.sourceFile).append(":").append(d.sourceRowNo)
                    .append(" 原文「").append(d.sourceQuote).append("」\n\n");
            sb.append("勾选处置：☐ 保留 ☐ 撤回　　手写结论：________________\n\n");
        }
        sb.append("勾选框位置与 confirmed.csv 的 diff_id 一一对应：将保留项的 diff_id 写入 "
                + "confirmed.csv（verdict_keep=true）。\n");
        try (BufferedWriter w = Files.newBufferedWriter(outDir.resolve(ExportBundle.PRINT_VIEW), StandardCharsets.UTF_8)) {
            w.write(sb.toString());
        }
    }

    /** 批次封面：仅封面含生成时间 */
    private static void writeCover(Path outDir, String businessDate, List<DiffRow> diffs,
                                   List<UnmatchedWriter.Entry> unmatched) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("# 药房差异处理单 · 批次封面\n\n");
        sb.append("- 业务日期：").append(businessDate).append("\n");
        sb.append("- 硬差异：").append(diffs.size()).append(" 条\n");
        sb.append("- 待确认：").append(unmatched.size()).append(" 条\n");
        sb.append("- 依据覆盖率：").append(diffs.stream().filter(d -> d.basisRule != null && !d.basisRule.isBlank()).count())
                .append("/").append(diffs.size()).append("\n");
        sb.append("- 生成时间：").append(java.time.LocalDateTime.now().toString()).append("（仅封面含时间）\n\n");
        sb.append("主体四件套（diff-table.csv / unmatched-manual.csv / manifest.json / 差异说明.md）"
                + "不含时间戳，重跑逐字节相同；本封面为附加件，不影响主体幂等性。\n");
        try (BufferedWriter w = Files.newBufferedWriter(outDir.resolve(ExportBundle.COVER), StandardCharsets.UTF_8)) {
            w.write(sb.toString());
        }
    }

    private static String shortClause(String clause) {
        if (clause == null) {
            return "";
        }
        String s = clause.split("[（;；]")[0];
        return s.length() > 24 ? s.substring(0, 24) + "…" : s;
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "（空）" : s;
    }
}
