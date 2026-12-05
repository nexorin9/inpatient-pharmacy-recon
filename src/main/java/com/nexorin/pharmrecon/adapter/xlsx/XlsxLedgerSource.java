package com.nexorin.pharmrecon.adapter.xlsx;

import com.nexorin.pharmrecon.adapter.SourceReadResult;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecException;
import com.nexorin.pharmrecon.util.NumberCleaner;
import com.nexorin.pharmrecon.util.Texts;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 药库管理系统导出的库存台账 xlsx 适配器。
 * 真实台账的坑集中在表头与行尾：多行表头、合并单元格、尾行合计行、空值与脏行。
 * 解析只认列角色不认列名；每一处异常都定位到 Excel 行号。
 */
public class XlsxLedgerSource {

    private static final Set<String> TOTAL_MARKERS = Set.of("合计", "总计", "小计", "total");

    private final SourceSpec spec;
    private final Path file;

    public XlsxLedgerSource(SourceSpec spec, Path file) {
        this.spec = spec;
        this.file = file;
    }

    public SourceReadResult read() {
        SourceReadResult result = new SourceReadResult(spec.name);
        // 只读打开：POI 默认以读写方式打开 xlsx，close() 时会把内存里的模型写回源文件，
        // 污染药库系统导出的原始台账（并可能挂上 sharedStrings 部件）。这里必须只读。
        try (Workbook workbook = WorkbookFactory.create(file.toFile(), null, true)) {
            Sheet sheet = spec.connection.sheet == null || spec.connection.sheet.isBlank()
                    ? workbook.getSheetAt(0)
                    : workbook.getSheet(spec.connection.sheet);
            if (sheet == null) {
                throw new SourceSpecException("schema_mismatch",
                        "台账里找不到工作表「" + spec.connection.sheet + "」：" + file);
            }
            int headerRows = spec.connection.headerRows == null ? 1 : spec.connection.headerRows;
            int headerRowIdx = headerRows - 1;
            Row header = sheet.getRow(headerRowIdx);
            if (header == null) {
                throw new SourceSpecException("schema_mismatch",
                        "台账第 " + headerRows + " 行表头是空的：" + file);
            }

            Map<Integer, String> columnNames = readColumnNames(sheet, header, headerRowIdx);

            Map<String, Integer> roleIndex = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : spec.columns.entrySet()) {
                int idx = indexOfColumn(columnNames, entry.getValue());
                if (idx >= 0) {
                    roleIndex.put(entry.getKey(), idx);
                }
            }
            for (String required : List.of("drug_text", "quantity")) {
                if (!roleIndex.containsKey(required)) {
                    throw new SourceSpecException("schema_mismatch",
                            "台账表头里找不到列「" + spec.columns.get(required) + "」（来源 " + spec.name + "）");
                }
            }

            int lastRow = sheet.getLastRowNum();
            result.rowsRead = Math.max(0, lastRow - headerRowIdx);

            for (int r = headerRowIdx + 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                int excelRow = r + 1;
                String rawLine = rawSlice(row, columnNames);

                String drugText = value(row, roleIndex, "drug_text");
                String drugCode = value(row, roleIndex, "drug_code");
                if (isTotalMarker(drugText) || isTotalMarker(drugCode)) {
                    result.logs.add("合计行已跳过（Excel 第 " + excelRow + " 行）");
                    continue;
                }
                if (Texts.isBlank(drugText)) {
                    result.problems.add(new SourceReadResult.RowProblem(excelRow, "药品名称为空", rawLine));
                    continue;
                }
                if (Texts.isBlank(drugCode)) {
                    result.problems.add(new SourceReadResult.RowProblem(excelRow,
                            "药品编码为空，无法与结算单对齐", rawLine));
                    continue;
                }
                BigDecimal quantity = NumberCleaner.parseNumber(value(row, roleIndex, "quantity"));
                if (quantity == null) {
                    result.problems.add(new SourceReadResult.RowProblem(excelRow,
                            "库存数量不可解析：「" + value(row, roleIndex, "quantity") + "」", rawLine));
                    continue;
                }
                LocalDateTime eventTime = Texts.parseDateTime(value(row, roleIndex, "event_time"));

                result.movements.add(new DrugMovement(
                        spec.name,
                        excelRow,
                        Texts.trimToNull(value(row, roleIndex, "doc_no")),
                        drugText.trim(),
                        drugCode.trim(),
                        Texts.trimToNull(value(row, roleIndex, "drug_code_nhsa")),
                        Texts.trimToNull(value(row, roleIndex, "spec_text")),
                        quantity,
                        Texts.trimToNull(value(row, roleIndex, "unit")),
                        Texts.trimToNull(value(row, roleIndex, "batch_no")),
                        spec.eventType == null ? "stock" : spec.eventType,
                        eventTime,
                        null,
                        null));
                result.rawLines.put(excelRow, rawLine);
            }
        } catch (SourceSpecException e) {
            throw e;
        } catch (Exception e) {
            throw new SourceSpecException("decode_error",
                    "台账读取失败：" + file + "（" + e.getMessage() + "）");
        }
        return result;
    }

    /** 读表头列名：合并单元格的值回填到被合并的每一列 */
    private Map<Integer, String> readColumnNames(Sheet sheet, Row header, int headerRowIdx) {
        Map<Integer, String> names = new LinkedHashMap<>();
        int lastCell = header.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            names.put(c, cellText(header.getCell(c)));
        }
        for (CellRangeAddress region : sheet.getMergedRegions()) {
            if (headerRowIdx < region.getFirstRow() || headerRowIdx > region.getLastRow()) {
                continue;
            }
            Row firstRow = sheet.getRow(region.getFirstRow());
            if (firstRow == null) {
                continue;
            }
            String topLeft = cellText(firstRow.getCell(region.getFirstColumn()));
            for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
                String current = names.get(c);
                if (current == null || current.isBlank()) {
                    names.put(c, topLeft);
                }
            }
        }
        return names;
    }

    private static int indexOfColumn(Map<Integer, String> columnNames, String columnName) {
        if (columnName == null) {
            return -1;
        }
        for (Map.Entry<Integer, String> entry : columnNames.entrySet()) {
            if (columnName.trim().equals(entry.getValue().trim())) {
                return entry.getKey();
            }
        }
        return -1;
    }

    private static boolean isTotalMarker(String v) {
        return v != null && TOTAL_MARKERS.contains(v.trim().toLowerCase());
    }

    private static String value(Row row, Map<String, Integer> roleIndex, String role) {
        Integer idx = roleIndex.get(role);
        if (idx == null) {
            return null;
        }
        return cellText(row.getCell(idx));
    }

    /** 单元格文本：数值不带科学计数法，日期统一格式 */
    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType() : cell.getCellType();
        switch (type) {
            case STRING:
                return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getLocalDateTimeCellValue()
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
                }
                return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case ERROR:
                return "#ERR";
            default:
                return "";
        }
    }

    /** 原文片段：把该行的实际单元格按顺序拼起来 */
    private static String rawSlice(Row row, Map<Integer, String> columnNames) {
        StringBuilder sb = new StringBuilder();
        int lastCell = row.getLastCellNum();
        for (int c = 0; c < lastCell; c++) {
            if (c > 0) {
                sb.append(" | ");
            }
            sb.append(cellText(row.getCell(c)));
        }
        return sb.toString();
    }
}
