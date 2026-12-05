package com.nexorin.pharmrecon.adapter.csv;

import com.nexorin.pharmrecon.adapter.SourceReadResult;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecException;
import com.nexorin.pharmrecon.util.NumberCleaner;
import com.nexorin.pharmrecon.util.Texts;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 供应商配送结算单 csv 适配器：只认列角色不认列名，每家供应商的列名列序都不同。
 * 缺列行、脏行、合计行全部定位到物理行号，不整批失败也不静默跳过。
 */
public class CsvSettlementSource {

    private static final Set<String> TOTAL_MARKERS = Set.of("合计", "总计", "小计", "total");

    private final SourceSpec spec;
    private final Path file;

    public CsvSettlementSource(SourceSpec spec, Path file) {
        this.spec = spec;
        this.file = file;
    }

    public SourceReadResult read() {
        SourceReadResult result = new SourceReadResult(spec.name);

        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new SourceSpecException("transient_error", "结算单读取失败：" + file + "（" + e.getMessage() + "）");
        }

        Charset declared = spec.connection.charset == null || spec.connection.charset.isBlank()
                ? null : Charset.forName(spec.connection.charset);
        Charset charset = EncodingProbe.resolve(bytes, declared);

        String text = new String(bytes, charset);
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }

        char delimiter = spec.connection.delimiter == null || spec.connection.delimiter.isBlank()
                ? ',' : spec.connection.delimiter.charAt(0);

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setAllowMissingColumnNames(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .build();

        List<CSVRecord> records;
        try (CSVParser parser = CSVParser.parse(text, format)) {
            records = parser.getRecords();
        } catch (IOException | IllegalArgumentException e) {
            throw new SourceSpecException("decode_error",
                    "结算单解析失败（" + e.getMessage() + "）：" + file);
        }

        if (records.isEmpty()) {
            result.logs.add("结算单没有可读内容");
            return result;
        }

        CSVRecord header = records.get(0);
        result.rowsRead = records.size() - 1;

        Map<String, Integer> roleIndex = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : spec.columns.entrySet()) {
            int idx = indexOfHeader(header, entry.getValue());
            if (idx >= 0) {
                roleIndex.put(entry.getKey(), idx);
            }
        }
        for (String required : List.of("drug_text", "quantity")) {
            if (!roleIndex.containsKey(required)) {
                throw new SourceSpecException("schema_mismatch",
                        "结算单表头里找不到列「" + spec.columns.get(required) + "」（来源 " + spec.name + "）");
            }
        }

        // 每条记录在原文里的起止位置：用于取原文片段与物理行号
        int[] starts = new int[records.size()];
        for (int i = 0; i < records.size(); i++) {
            starts[i] = (int) records.get(i).getCharacterPosition();
        }

        for (int i = 1; i < records.size(); i++) {
            CSVRecord record = records.get(i);
            int lineNo = lineNumberAt(text, starts[i]);
            String rawLine = rawSlice(text, starts, i);

            if (record.size() != header.size()) {
                result.problems.add(new SourceReadResult.RowProblem(lineNo,
                        record.size() < header.size()
                                ? "缺列行（表头 " + header.size() + " 列，本行只有 " + record.size() + " 列）"
                                : "多列行（表头 " + header.size() + " 列，本行 " + record.size() + " 列）",
                        rawLine));
                continue;
            }

            String drugText = value(record, roleIndex, "drug_text");
            String drugCode = value(record, roleIndex, "drug_code");
            if (isTotalMarker(drugText) || isTotalMarker(drugCode)) {
                result.logs.add("合计行已跳过（第 " + lineNo + " 行）");
                continue;
            }
            if (Texts.isBlank(drugText)) {
                result.problems.add(new SourceReadResult.RowProblem(lineNo, "药品名称为空", rawLine));
                continue;
            }
            if (Texts.isBlank(drugCode)) {
                result.problems.add(new SourceReadResult.RowProblem(lineNo, "药品编码为空，无法与台账对齐", rawLine));
                continue;
            }
            BigDecimal quantity = NumberCleaner.parseNumber(value(record, roleIndex, "quantity"));
            if (quantity == null) {
                result.problems.add(new SourceReadResult.RowProblem(lineNo,
                        "数量不可解析：「" + value(record, roleIndex, "quantity") + "」", rawLine));
                continue;
            }
            LocalDateTime eventTime = Texts.parseDateTime(value(record, roleIndex, "event_time"));

            result.movements.add(new DrugMovement(
                    spec.name,
                    lineNo,
                    Texts.trimToNull(value(record, roleIndex, "doc_no")),
                    drugText.trim(),
                    drugCode.trim(),
                    Texts.trimToNull(value(record, roleIndex, "drug_code_nhsa")),
                    Texts.trimToNull(value(record, roleIndex, "spec_text")),
                    quantity,
                    Texts.trimToNull(value(record, roleIndex, "unit")),
                    Texts.trimToNull(value(record, roleIndex, "batch_no")),
                    spec.eventType == null ? "settlement" : spec.eventType,
                    eventTime,
                    NumberCleaner.parseNumber(value(record, roleIndex, "amount")),
                    null));
            result.rawLines.put(lineNo, rawLine);
        }

        return result;
    }

    private static boolean isTotalMarker(String v) {
        return v != null && TOTAL_MARKERS.contains(v.trim().toLowerCase());
    }

    private static int indexOfHeader(CSVRecord header, String columnName) {
        if (columnName == null) {
            return -1;
        }
        for (int i = 0; i < header.size(); i++) {
            if (columnName.trim().equals(header.get(i).trim())) {
                return i;
            }
        }
        return -1;
    }

    private static String value(CSVRecord record, Map<String, Integer> roleIndex, String role) {
        Integer idx = roleIndex.get(role);
        if (idx == null || idx >= record.size()) {
            return null;
        }
        return record.get(idx);
    }

    /** 物理行号：从记录起始字符位置回推到行首 */
    private static int lineNumberAt(String text, int charPosition) {
        int line = 1;
        for (int i = 0; i < charPosition && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** 原文片段：本条记录在原文中的整段文本（含引号内换行） */
    private static String rawSlice(String text, int[] starts, int index) {
        int from = starts[index];
        int to = index + 1 < starts.length ? starts[index + 1] : text.length();
        String slice = text.substring(from, Math.min(to, text.length()));
        return slice.replaceAll("[\\r\\n]+$", "");
    }

    /** 便于测试：读到的行数与流水数 */
    public List<DrugMovement> movements(SourceReadResult result) {
        return new ArrayList<>(result.movements);
    }
}
