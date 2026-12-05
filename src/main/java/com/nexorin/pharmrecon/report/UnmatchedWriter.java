package com.nexorin.pharmrecon.report;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * unmatched-manual.csv（id35）：未对齐 / 歧义拒绝归并 / 待确认三类进人工清单。
 * 清单要能直接当保管员的工作单用：每行写清为什么进清单、该找谁确认、需要补什么材料。
 * 人工清单条目不进硬差异统计。
 */
public final class UnmatchedWriter {

    public static final String FILE_NAME = "unmatched-manual.csv";

    public static final List<String> COLUMNS = List.of(
            "diff_id", "reason_type", "drug_text", "drug_code", "unit", "batch_no",
            "source_file", "source_row_no", "source_quote", "need_from", "need_material");

    /** 一条人工清单条目 */
    public record Entry(String diffId, String reasonType, String drugText, String drugCode,
                        String unit, String batchNo, String sourceFile, String sourceRowNo,
                        String sourceQuote, String needFrom, String needMaterial) {
    }

    /** 三类 reason_type */
    public static final String UNMATCHED = "未对齐";
    public static final String AMBIGUOUS = "歧义拒绝归并";
    public static final String DEFERRED = "待确认";

    /** 由差异类型映射：该找谁确认 + 需补什么 */
    public static String[] needFromMaterial(String reasonType, String diffType) {
        if (DEFERRED.equals(reasonType) && ("批次差".equals(diffType) || "时点差".equals(diffType))) {
            return new String[]{"供应商", "核对配送批号/账期归属并补书面确认"};
        }
        if (AMBIGUOUS.equals(reasonType)) {
            return new String[]{"药库", "核对院内药品字典规格与拆零归属，补唯一编码"};
        }
        return new String[]{"HIS", "核对药品编码与字典映射，补正确编码或规格"};
    }

    /** 写人工清单；按 diff_id 稳定排序保证跨次一致 */
    public static Path write(Path outDir, List<Entry> entries) throws IOException {
        Files.createDirectories(outDir);
        Path csv = outDir.resolve(FILE_NAME);
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(Entry::diffId, Comparator.nullsLast(Comparator.naturalOrder())));
        try (BufferedWriter w = Files.newBufferedWriter(csv, StandardCharsets.UTF_8)) {
            w.write('\uFEFF');
            w.write(String.join(",", COLUMNS));
            w.newLine();
            for (Entry e : sorted) {
                w.write(String.join(",",
                        esc(e.diffId), esc(e.reasonType), esc(e.drugText), esc(e.drugCode),
                        esc(e.unit), esc(e.batchNo), esc(e.sourceFile), esc(e.sourceRowNo),
                        esc(e.sourceQuote), esc(e.needFrom), esc(e.needMaterial)));
                w.newLine();
            }
        }
        return csv;
    }

    static String esc(String v) {
        if (v == null) {
            return "";
        }
        if (v.indexOf(',') < 0 && v.indexOf('"') < 0 && v.indexOf('\n') < 0) {
            return v;
        }
        return '"' + v.replace("\"", "\"\"") + '"';
    }
}
