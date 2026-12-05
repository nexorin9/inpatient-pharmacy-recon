package com.nexorin.pharmrecon.terminal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 终端渲染核心：差异摘要 + 定宽明细表；终端太窄时自动切竖排明细。
 *
 * <p>本产品的交付形态是批处理 CLI，终端画面就是它唯一的界面，所以这一层要当真界面做：
 * <ul>
 *   <li>所有色值、列宽、缩进、文案、截断标记都从 {@code tokens.properties} 取，
 *       源码里不写裸色值与裸列宽；</li>
 *   <li>数字列右对齐（等宽字体下形成竖直基准线），对账就是比数字；</li>
 *   <li>中文按<b>显示宽度</b>算列宽（一个汉字两列），否则整张表会错位；</li>
 *   <li>终端放不下时先压缩弹性列、再丢低优先列，绝不折行——折行会让列对不上。</li>
 * </ul>
 */
public final class TerminalRenderer {

    /** 明细表的一列：表头文字、列宽上限、压缩下限、丢列优先级、压缩顺序 */
    private record Column(String key,
                          String headerKey,
                          String widthKey,
                          String minKey,
                          boolean right,
                          int dropOrder,
                          int shrinkOrder) {

        /** 弹性列：终端不够宽时可以压缩，但压不到 minKey 以下 */
        boolean elastic() {
            return minKey != null;
        }
    }

    /** 排版结果：最终采用的列与各列宽度 */
    private record Plan(List<Column> columns, Map<Column, Integer> widths) {
    }

    private static final Column COL_INDEX =
            new Column("index", "col.header.index", "col.width.index", null, true, 0, 0);
    private static final Column COL_TYPE =
            new Column("type", "col.header.diff-type", "col.width.diff-type", null, false, 0, 0);
    private static final Column COL_DRUG =
            new Column("drug", "col.header.drug", "col.width.drug", "col.min.drug", false, 0, 4);
    private static final Column COL_CODE =
            new Column("code", "col.header.code", "col.width.code", null, false, 70, 0);
    private static final Column COL_QTY_LEDGER =
            new Column("qty-ledger", "col.header.quantity-ledger", "col.width.quantity", null, true, 0, 0);
    private static final Column COL_QTY_VENDOR =
            new Column("qty-vendor", "col.header.quantity-vendor", "col.width.quantity", null, true, 0, 0);
    private static final Column COL_QTY_HIS =
            new Column("qty-his", "col.header.quantity-his", "col.width.quantity", null, true, 40, 0);
    private static final Column COL_UNIT =
            new Column("unit", "col.header.unit", "col.width.unit", null, false, 60, 0);
    private static final Column COL_BATCH =
            new Column("batch", "col.header.batch", "col.width.batch", null, false, 50, 0);
    private static final Column COL_RULE =
            new Column("rule", "col.header.rule", "col.width.rule", null, false, 55, 0);
    private static final Column COL_BASIS =
            new Column("basis", "col.header.basis", "col.width.basis", "col.min.basis", false, 45, 3);
    private static final Column COL_SOURCE =
            new Column("source", "col.header.source", "col.width.source", "col.min.source", false, 45, 2);
    private static final Column COL_QUOTE =
            new Column("quote", "col.header.quote", "col.width.quote", "col.min.quote", false, 65, 1);

    /** 整列都是空值时也不丢的列（序号与差异类型是这张表的骨架） */
    private static final Set<String> ALWAYS_KEEP = Set.of("index", "type");

    private final TokenRegistry tokens;
    private final ConsoleStyle style;

    public TerminalRenderer(TokenRegistry tokens, ConsoleStyle style) {
        this.tokens = tokens;
        this.style = style;
    }

    /**
     * 满数据态：差异摘要 + 差异明细。
     *
     * @param rows           差异行快照
     * @param deferredCount  判不了的条数
     * @param unmatchedCount 未对齐的条数
     * @param terminalWidth  终端宽度（列宽自适应按它算）
     */
    public String render(List<DiffRowView> rows, int deferredCount, int unmatchedCount, int terminalWidth) {
        StringBuilder sb = new StringBuilder();
        sb.append(renderSummary(rows, deferredCount, unmatchedCount, terminalWidth));
        sb.append('\n');
        sb.append(renderDetail(rows, terminalWidth));
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 差异摘要：按差异类型分组，每组给 TOP N 条与合计条数
    // ------------------------------------------------------------------

    public String renderSummary(List<DiffRowView> rows, int deferredCount, int unmatchedCount, int terminalWidth) {
        String profile = tokens.widthProfile(terminalWidth);
        StringBuilder sb = new StringBuilder();
        String indent = spaces(tokens.getInt("layout.indent.summary"));
        Map<String, List<DiffRowView>> groups = groupByType(rows);

        if (TokenRegistry.PROFILE_VERTICAL.equals(profile)) {
            // 竖排档：摘要压成一行统计，明细靠下面的块
            sb.append(style.accent(tokens.get("copy.full.title"))).append("  ").append(typeCounts(groups));
            sb.append(" · ").append(tokens.get("label.summary.deferred")).append(" ").append(deferredCount);
            sb.append(" · ").append(tokens.get("label.summary.unmatched")).append(" ").append(unmatchedCount);
            sb.append('\n');
            return sb.toString();
        }

        sb.append(style.accent(tokens.get("copy.full.title"))).append('\n');
        int labelWidth = 0;
        for (String type : groups.keySet()) {
            labelWidth = Math.max(labelWidth, TextWidth.of(tokens.diffLabel(type)));
        }
        int topN = tokens.getInt("layout.summary.top-n");
        for (Map.Entry<String, List<DiffRowView>> entry : groups.entrySet()) {
            String type = entry.getKey();
            List<DiffRowView> group = entry.getValue();
            sb.append(indent)
                    .append(TextWidth.pad(tokens.diffLabel(type), labelWidth, false))
                    .append("  ").append(group.size()).append(" 条");
            if (group.size() > topN) {
                sb.append("（TOP ").append(topN).append("）");
            }
            sb.append('\n');

            int shown = Math.min(topN, group.size());
            int nameWidth = 0;
            int ledgerWidth = 0;
            for (int i = 0; i < shown; i++) {
                DiffRowView row = group.get(i);
                nameWidth = Math.max(nameWidth, TextWidth.of(row.drugText()));
                ledgerWidth = Math.max(ledgerWidth, TextWidth.of(row.ledgerQuantityText()));
            }
            for (int i = 0; i < shown; i++) {
                DiffRowView row = group.get(i);
                sb.append(indent).append(indent).append("- ")
                        .append(TextWidth.pad(row.drugText(), nameWidth, false))
                        .append("  ").append(tokens.get("label.ledger")).append(" ")
                        .append(TextWidth.pad(row.ledgerQuantityText(), ledgerWidth, true))
                        .append(" | ").append(tokens.get("label.settlement")).append(" ")
                        .append(row.vendorQuantityText())
                        .append("  ").append(style.muted(row.basisRule()))
                        .append('\n');
            }
            if (group.size() > topN) {
                sb.append(indent).append(indent)
                        .append(style.muted(String.format(Locale.ROOT, tokens.get("copy.more"), group.size() - topN)))
                        .append('\n');
            }
        }
        sb.append(indent)
                .append(tokens.get("label.summary.deferred")).append(" ").append(deferredCount).append(" 条 · ")
                .append(tokens.get("label.summary.unmatched")).append(" ").append(unmatchedCount).append(" 条")
                .append('\n');
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 差异明细：定宽表格（宽终端）或竖排块（窄终端）
    // ------------------------------------------------------------------

    public String renderDetail(List<DiffRowView> rows, int terminalWidth) {
        String profile = tokens.widthProfile(terminalWidth);
        if (TokenRegistry.PROFILE_VERTICAL.equals(profile)) {
            return renderVertical(rows, terminalWidth);
        }
        return renderTable(rows, terminalWidth, profile);
    }

    private String renderTable(List<DiffRowView> rows, int terminalWidth, String profile) {
        Plan plan = plan(candidateColumns(profile), rows, terminalWidth, profile);
        if (plan.columns().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(tokens.get("label.detail")).append(" ").append(rows.size()).append(" 条").append('\n');
        sb.append(headerLine(plan)).append('\n');
        sb.append(separator(plan)).append('\n');
        for (int i = 0; i < rows.size(); i++) {
            sb.append(rowLine(plan, rows.get(i), i, profile)).append('\n');
        }
        return sb.toString();
    }

    private String renderVertical(List<DiffRowView> rows, int terminalWidth) {
        StringBuilder sb = new StringBuilder();
        String detailIndent = spaces(tokens.getInt("layout.indent.detail"));
        String quoteIndent = spaces(tokens.getInt("layout.indent.quote"));
        String marker = tokens.get("layout.truncate.marker");
        int quoteWidth = Math.min(tokens.getInt("format.source.quote.max"),
                Math.max(0, terminalWidth - TextWidth.of(quoteIndent)));
        int detailWidth = Math.max(0, terminalWidth - TextWidth.of(detailIndent));
        // 依据与来源两行都带标签前缀，截断预算要把前缀算进去，否则这两行照样折行
        int basisWidth = Math.max(0, detailWidth - TextWidth.of(tokens.get("label.basis") + " "));
        int originWidth = Math.max(0, detailWidth - TextWidth.of(tokens.get("label.origin") + " "));
        for (int i = 0; i < rows.size(); i++) {
            DiffRowView row = rows.get(i);
            sb.append("[").append(i + 1).append("] ")
                    .append(style.diffShortLabel(row.diffType()))
                    .append("  ").append(row.drugText());
            if (!isBlank(row.drugCode())) {
                sb.append("  ").append(row.drugCode());
            }
            sb.append('\n');
            sb.append(detailIndent)
                    .append(tokens.get("label.ledger")).append(" ").append(row.ledgerQuantityText())
                    .append(" | ").append(tokens.get("label.settlement")).append(" ").append(row.vendorQuantityText());
            if (!isBlank(row.hisQuantity())) {
                sb.append(" | ").append(tokens.get("col.header.quantity-his")).append(" ").append(row.hisQuantity());
            }
            sb.append(" | ").append(tokens.get("label.unit")).append(" ").append(row.unitPair()).append('\n');
            sb.append(detailIndent).append(tokens.get("label.batch")).append(" ")
                    .append(isBlank(row.batchNo()) ? tokens.get("label.empty") : row.batchNo()).append('\n');
            // 依据全文可能很长，竖排档按终端宽度截断；完整依据在差异表与导出包里
            String basis = row.basisRule() + " · " + row.basisClause();
            sb.append(detailIndent).append(tokens.get("label.basis")).append(" ")
                    .append(style.muted(TextWidth.truncate(basis, basisWidth, marker))).append('\n');
            sb.append(detailIndent).append(tokens.get("label.origin")).append(" ")
                    .append(TextWidth.truncate(row.sourceFile() + ":" + row.sourceRowNo(), originWidth, marker))
                    .append('\n');
            sb.append(quoteIndent)
                    .append(TextWidth.truncate(row.sourceQuote(), quoteWidth, marker))
                    .append('\n');
            sb.append('\n');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // 列宽自适应
    // ------------------------------------------------------------------

    /** 各版式的候选列（版式决定「有没有」，终端宽度决定「放不放得下」） */
    private List<Column> candidateColumns(String profile) {
        List<Column> columns = new ArrayList<>(List.of(
                COL_INDEX, COL_TYPE, COL_DRUG, COL_CODE,
                COL_QTY_LEDGER, COL_QTY_VENDOR, COL_QTY_HIS, COL_UNIT,
                COL_BATCH, COL_RULE));
        if (TokenRegistry.PROFILE_NARROW.equals(profile)) {
            columns.add(COL_SOURCE);
            return columns;
        }
        columns.add(COL_BASIS);
        columns.add(COL_SOURCE);
        if (!TokenRegistry.PROFILE_STANDARD.equals(profile)) {
            columns.add(COL_QUOTE);
        }
        return columns;
    }

    /**
     * 定宽排版：先按内容算列宽，再压缩弹性列，最后才丢低优先列。
     *
     * <p>顺序有讲究：药名是保管员第一眼要找的东西，所以宁可丢「院内编码」也不压药名；
     * 而依据与来源路径是「判得对」的证据，压到下限也不能丢。
     */
    private Plan plan(List<Column> candidates, List<DiffRowView> rows, int terminalWidth, String profile) {
        List<Column> columns = new ArrayList<>();
        Map<Column, Integer> widths = new LinkedHashMap<>();
        for (Column column : candidates) {
            int content = 0;
            for (int i = 0; i < rows.size(); i++) {
                content = Math.max(content, TextWidth.of(cellText(column, rows.get(i), i, profile)));
            }
            if (content == 0 && !ALWAYS_KEEP.contains(column.key())) {
                // 整列都是空值（如 HIS 只读视图尚未接入），不占画面
                continue;
            }
            int cap = tokens.getInt(column.widthKey());
            int header = TextWidth.of(tokens.get(column.headerKey()));
            widths.put(column, Math.min(Math.max(content, header), cap));
            columns.add(column);
        }

        List<Column> elastic = new ArrayList<>();
        for (Column column : columns) {
            if (column.elastic()) {
                elastic.add(column);
            }
        }
        elastic.sort(Comparator.comparingInt(Column::shrinkOrder));
        for (Column column : elastic) {
            int min = tokens.getInt(column.minKey());
            while (total(columns, widths) > terminalWidth && widths.get(column) > min) {
                widths.put(column, widths.get(column) - 1);
            }
        }

        while (total(columns, widths) > terminalWidth && columns.size() > 1) {
            Column victim = null;
            for (Column column : columns) {
                // dropOrder 为 0 的列是这张表的骨架（序号、差异类型、药名、两侧数量），永不丢
                if (column.dropOrder() <= 0) {
                    continue;
                }
                if (victim == null || column.dropOrder() > victim.dropOrder()) {
                    victim = column;
                }
            }
            if (victim == null) {
                break;
            }
            columns.remove(victim);
            widths.remove(victim);
        }
        return new Plan(List.copyOf(columns), widths);
    }

    private int total(List<Column> columns, Map<Column, Integer> widths) {
        if (columns.isEmpty()) {
            return 0;
        }
        int sum = 0;
        for (Column column : columns) {
            sum += widths.get(column);
        }
        return sum + tokens.getInt("layout.gap") * (columns.size() - 1);
    }

    // ------------------------------------------------------------------
    // 行渲染
    // ------------------------------------------------------------------

    private String headerLine(Plan plan) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < plan.columns().size(); i++) {
            Column column = plan.columns().get(i);
            if (i > 0) {
                sb.append(gap());
            }
            int width = plan.widths().get(column);
            String text = TextWidth.truncate(tokens.get(column.headerKey()), width, tokens.get("layout.truncate.marker"));
            sb.append(style.paint("color.header", TextWidth.pad(text, width, column.right())));
        }
        return sb.toString();
    }

    private String rowLine(Plan plan, DiffRowView row, int index, String profile) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < plan.columns().size(); i++) {
            Column column = plan.columns().get(i);
            if (i > 0) {
                sb.append(gap());
            }
            int width = plan.widths().get(column);
            // 内容超出列宽（列被压缩过）时截断，绝不让单元格把这一行撑长——撑长就错位
            String plain = TextWidth.truncate(cellText(column, row, index, profile), width,
                    tokens.get("layout.truncate.marker"));
            String padded = TextWidth.pad(plain, width, column.right());
            sb.append(paintCell(column, row, padded));
        }
        return sb.toString();
    }

    private String paintCell(Column column, DiffRowView row, String padded) {
        if ("type".equals(column.key())) {
            return style.paint(tokens.diffColorKey(row.diffType()), padded);
        }
        if ("basis".equals(column.key())) {
            return style.muted(padded);
        }
        if ("source".equals(column.key())) {
            return style.dim(padded);
        }
        return padded;
    }

    private String separator(Plan plan) {
        return tokens.get("layout.separator").repeat(total(plan.columns(), plan.widths()));
    }

    /** 单元格文字（未着色）：宽度计算与渲染共用同一份口径 */
    private String cellText(Column column, DiffRowView row, int index, String profile) {
        return switch (column.key()) {
            case "index" -> String.valueOf(index + 1);
            case "type" -> TokenRegistry.PROFILE_NARROW.equals(profile)
                    ? tokens.diffShortLabel(row.diffType())
                    : tokens.diffLabel(row.diffType());
            case "drug" -> nz(row.drugText());
            case "code" -> nz(row.drugCode());
            case "qty-ledger" -> row.ledgerQuantityText();
            case "qty-vendor" -> row.vendorQuantityText();
            case "qty-his" -> nz(row.hisQuantity());
            case "unit" -> row.unitPair();
            case "batch" -> nz(row.batchNo());
            case "rule" -> nz(row.basisRule());
            case "basis" -> nz(row.basisClause());
            case "source" -> nz(row.sourceFile()) + ":" + nz(row.sourceRowNo());
            case "quote" -> nz(row.sourceQuote());
            default -> "";
        };
    }

    // ------------------------------------------------------------------
    // 分组与小工具
    // ------------------------------------------------------------------

    /** 按差异类型分组，组内顺序按差异类型在画面上的先后（DIFF_ORDER） */
    private Map<String, List<DiffRowView>> groupByType(List<DiffRowView> rows) {
        List<DiffRowView> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparingInt((DiffRowView row) -> tokens.diffOrder(row.diffType())));
        Map<String, List<DiffRowView>> groups = new LinkedHashMap<>();
        for (DiffRowView row : sorted) {
            groups.computeIfAbsent(row.diffType(), key -> new ArrayList<>()).add(row);
        }
        return groups;
    }

    /** 单行统计：数量差 2 / 单位换算差 3 */
    private String typeCounts(Map<String, List<DiffRowView>> groups) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<DiffRowView>> entry : groups.entrySet()) {
            if (sb.length() > 0) {
                sb.append(" / ");
            }
            sb.append(tokens.diffLabel(entry.getKey())).append(" ").append(entry.getValue().size());
        }
        return sb.toString();
    }

    private String gap() {
        return " ".repeat(tokens.getInt("layout.gap"));
    }

    private static String spaces(int count) {
        return " ".repeat(Math.max(0, count));
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
