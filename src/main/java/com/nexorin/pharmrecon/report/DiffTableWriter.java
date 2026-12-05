package com.nexorin.pharmrecon.report;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 差异表导出：out/&lt;业务日期&gt;/diff-table.csv。
 * 列顺序即契约，写成 UTF-8 with BOM（Excel 直开不乱码）。
 */
public final class DiffTableWriter {

    /** 差异表列顺序（导出包契约，改动须同步 spec.md §6.2 与 id10） */
    public static final List<String> COLUMNS = List.of(
            "diff_id",
            "diff_type",
            "drug_text",
            "drug_code",
            "quantity_his",
            "quantity_ledger",
            "quantity_vendor",
            "unit",
            "batch_no",
            "basis_rule",
            "basis_clause",
            "source_file",
            "source_row_no",
            "source_quote",
            "verdict");

    public static final String FILE_NAME = "diff-table.csv";

    private DiffTableWriter() {
    }

    /** 写差异表，返回落盘路径 */
    public static Path write(Path outDir, List<DiffRow> rows) throws IOException {
        Files.createDirectories(outDir);
        Path csv = outDir.resolve(FILE_NAME);
        try (BufferedWriter writer = Files.newBufferedWriter(csv, StandardCharsets.UTF_8)) {
            writer.write('﻿');
            writer.write(String.join(",", COLUMNS));
            writer.newLine();
            for (DiffRow row : rows) {
                writer.write(String.join(",",
                        escape(row.diffId),
                        escape(row.diffType),
                        escape(row.drugText),
                        escape(row.drugCode),
                        escape(row.quantityHis),
                        escape(row.quantityLedger),
                        escape(row.quantityVendor),
                        escape(row.unit),
                        escape(row.batchNo),
                        escape(row.basisRule),
                        escape(row.basisClause),
                        escape(row.sourceFile),
                        escape(row.sourceRowNo),
                        escape(row.sourceQuote),
                        escape(row.verdict)));
                writer.newLine();
            }
        }
        return csv;
    }

    /** csv 字段转义：含逗号/引号/换行的字段用双引号包起来 */
    static String escape(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf(',') < 0 && value.indexOf('"') < 0 && value.indexOf('\n') < 0 && value.indexOf('\r') < 0) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
