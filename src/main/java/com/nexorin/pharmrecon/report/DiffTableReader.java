package com.nexorin.pharmrecon.report;

import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 读回 diff-table.csv（UTF-8 with BOM），供 submit 闸门与幂等校验使用 */
public final class DiffTableReader {

    private DiffTableReader() {
    }

    public static List<DiffRow> read(Path file) throws java.io.IOException {
        List<DiffRow> out = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String header = r.readLine();
            if (header == null) {
                return out;
            }
            header = stripBom(header);
            List<String> cols = Arrays.asList(header.split(",", -1));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] cells = split(line);
                DiffRow row = new DiffRow();
                for (int i = 0; i < cols.size() && i < cells.length; i++) {
                    String v = cells[i];
                    switch (cols.get(i)) {
                        case "diff_id" -> row.diffId = v;
                        case "diff_type" -> row.diffType = v;
                        case "drug_text" -> row.drugText = v;
                        case "drug_code" -> row.drugCode = v;
                        case "quantity_his" -> row.quantityHis = v;
                        case "quantity_ledger" -> row.quantityLedger = v;
                        case "quantity_vendor" -> row.quantityVendor = v;
                        case "unit" -> row.unit = v;
                        case "batch_no" -> row.batchNo = v;
                        case "basis_rule" -> row.basisRule = v;
                        case "basis_clause" -> row.basisClause = v;
                        case "source_file" -> row.sourceFile = v;
                        case "source_row_no" -> row.sourceRowNo = v;
                        case "source_quote" -> row.sourceQuote = v;
                        case "verdict" -> row.verdict = v;
                        default -> { }
                    }
                }
                out.add(row);
            }
        }
        return out;
    }

    private static String stripBom(String s) {
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }

    private static String[] split(String line) {
        // 简化 CSV 解析：按逗号切，处理双引号包裹字段（含逗号）
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuote && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    inQuote = !inQuote;
                }
            } else if (c == ',' && !inQuote) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }
}
