package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.report.DiffRow;
import com.nexorin.pharmrecon.terminal.ConsoleStyle;
import com.nexorin.pharmrecon.terminal.DiffRowView;
import com.nexorin.pharmrecon.terminal.TerminalRenderer;
import com.nexorin.pharmrecon.terminal.TextWidth;
import com.nexorin.pharmrecon.terminal.TokenRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 终端渲染核心回归：定宽表格不错位、数字右对齐、长药名截断、窄终端切竖排明细。
 *
 * <p>终端画面是本产品唯一的界面，渲染错了没人能第一时间看出来——所以这里逐档宽度都断言
 * 「每一行的显示宽度相同」，这是对齐坏掉时最先暴露的信号。
 */
class TerminalRendererTest {

    private static final int[] WIDTHS = {80, 100, 120, 160};

    private TerminalRenderer renderer(TokenRegistry tokens) {
        return new TerminalRenderer(tokens, ConsoleStyle.create(tokens, false));
    }

    /** 一条差异快照 */
    private DiffRowView view(String type, String drug, String code, String ledgerQty, String ledgerUnit,
                              String vendorQty, String vendorUnit, String rule) {
        return new DiffRowView(
                "D0000000001", type, drug, code,
                ledgerQty, ledgerUnit, vendorQty, vendorUnit,
                "", "SAMPLE-BATCH-A01", rule,
                "domain/rules/医保违规负面清单.md §3.3「超标准收费：……改变计价单位多收费」",
                "tests/samples/vendor-settlement.csv", "2",
                "SAMPLE-PS20261118-001,示例供应商A,YP000123,阿莫西林胶囊,0.25g*24粒,盒,SAMPLE-BATCH-A01,10,12.50,125.00",
                "硬差异");
    }

    private List<DiffRowView> sample() {
        return List.of(
                view("数量差", "复方氨基酸注射液", "YP000654", "100", "瓶", "20", "瓶", "R1"),
                view("数量差", "头孢曲松钠注射液", "YP000456", "8", "支", "10", "支", "R1"),
                view("单位换算差", "阿莫西林胶囊", "YP000123", "240", "粒", "10", "盒", "R3"),
                view("单位换算差", "㐀蒿鳖软胶囊", "YP000321", "36", "粒", "3", "盒", "R3"));
    }

    /** 表格区（表头 + 分隔线 + 数据行）的行 */
    private List<String> tableLines(String rendered) {
        List<String> lines = new java.util.ArrayList<>();
        boolean inTable = false;
        for (String line : rendered.split("\n", -1)) {
            if (line.startsWith("差异明细")) {
                inTable = true;
                continue;
            }
            if (inTable && !line.isBlank()) {
                lines.add(line);
            }
        }
        return lines;
    }

    @Test
    void 四档终端宽度下表格都不错位() {
        TokenRegistry tokens = TokenRegistry.load();
        TerminalRenderer renderer = renderer(tokens);
        for (int width : WIDTHS) {
            String rendered = renderer.renderDetail(sample(), width);
            List<String> lines = tableLines(rendered);
            assertFalse(lines.isEmpty(), width + " 列下应渲染出表格");
            int tableWidth = TextWidth.of(lines.get(0));
            for (String line : lines) {
                assertEquals(tableWidth, TextWidth.of(line),
                        width + " 列下每一行的显示宽度应相同（表格错位）：\n" + rendered);
            }
            assertTrue(tableWidth <= width,
                    width + " 列下的表格不应超出终端宽度，实际 " + tableWidth + "：\n" + rendered);
        }
    }

    @Test
    void 数字列右对齐() {
        TokenRegistry tokens = TokenRegistry.load();
        TerminalRenderer renderer = renderer(tokens);
        // 两条数量位数不同的差异：右对齐时两行的数量列右端应落在同一列
        List<DiffRowView> rows = List.of(
                view("数量差", "药甲", "YP000001", "100", "甲", "9", "乙", "R1"),
                view("数量差", "药乙", "YP000002", "7", "甲", "9", "乙", "R1"));
        String rendered = renderer.renderDetail(rows, 160);
        List<String> lines = tableLines(rendered);
        String first = lines.get(2);
        String second = lines.get(3);
        int firstEnd = TextWidth.of(first.substring(0, first.indexOf("甲") + 1));
        int secondEnd = TextWidth.of(second.substring(0, second.indexOf("乙") + 1));
        assertEquals(firstEnd, secondEnd, "数量列应右对齐（两行数量右端应在同一列）：\n" + rendered);
    }

    @Test
    void 长药名按令牌列宽截断并带省略标记() {
        TokenRegistry tokens = TokenRegistry.load();
        TerminalRenderer renderer = renderer(tokens);
        String longName = "复方氨基酸注射液（12.5ml:500ml）高渗氯化钠注射液";
        String rendered = renderer.renderDetail(List.of(view("数量差", longName, "YP000654", "100", "瓶", "20", "瓶", "R1")), 160);
        List<String> lines = tableLines(rendered);
        String header = lines.get(0);
        String data = lines.get(2);
        int drugWidth = TextWidth.of("药品名称");
        assertTrue(data.contains(tokens.get("layout.truncate.marker")), "超长药名应带省略标记：\n" + data);
        assertFalse(data.contains(longName), "超长药名不应原样出现在表格里");
        assertTrue(drugWidth <= tokens.getInt("col.width.drug"), "药名列宽不应超过令牌上限");
        assertEquals(TextWidth.of(header), TextWidth.of(data), "截断后表格仍应逐行等宽：\n" + rendered);
    }

    @Test
    void 窄终端切竖排明细宽终端切表格() {
        TokenRegistry tokens = TokenRegistry.load();
        TerminalRenderer renderer = renderer(tokens);
        String narrow = renderer.renderDetail(sample(), 79);
        assertTrue(narrow.contains("[1]"), "80 列以下应走竖排明细：\n" + narrow);
        assertFalse(narrow.contains("药品名称"), "竖排明细不应渲染表格表头：\n" + narrow);
        for (String line : narrow.split("\n", -1)) {
            assertTrue(TextWidth.of(line) <= 79,
                    "竖排明细不应折行（超出终端宽度）：\n" + narrow);
        }

        String wide = renderer.renderDetail(sample(), 160);
        assertTrue(wide.contains("药品名称"), "160 列应走定宽表格：\n" + wide);
        assertFalse(wide.contains("[1]"), "表格模式不应渲染竖排块：\n" + wide);
    }

    @Test
    void 摘要按差异类型分组并给TOPN与合计条数() {
        TokenRegistry tokens = TokenRegistry.load();
        TerminalRenderer renderer = renderer(tokens);
        List<DiffRowView> rows = List.of(
                view("数量差", "药一", "YP000001", "100", "甲", "9", "乙", "R1"),
                view("数量差", "药二", "YP000002", "100", "甲", "9", "乙", "R1"),
                view("数量差", "药三", "YP000003", "100", "甲", "9", "乙", "R1"),
                view("数量差", "药四", "YP000004", "100", "甲", "9", "乙", "R1"),
                view("单位换算差", "药五", "YP000005", "100", "甲", "9", "乙", "R3"));
        String summary = renderer.renderSummary(rows, 2, 3, 160);
        assertTrue(summary.contains(tokens.diffLabel("数量差")), "摘要应给出差异类型分组：\n" + summary);
        assertTrue(summary.contains(tokens.diffLabel("单位换算差")), "摘要应给出差异类型分组：\n" + summary);
        assertTrue(summary.contains("4 条"), "摘要应给出分组合计条数：\n" + summary);
        int topN = tokens.getInt("layout.summary.top-n");
        assertTrue(summary.contains("TOP " + topN), "超过 TOP N 的分组应标注 TOP N：\n" + summary);
        assertTrue(summary.contains(String.format(java.util.Locale.ROOT, tokens.get("copy.more"), 4 - topN)),
                "超过 TOP N 的分组应给出剩余条数：\n" + summary);
        assertTrue(summary.contains(tokens.get("label.summary.deferred")), "摘要应给出判不了条数");
        assertTrue(summary.contains(tokens.get("label.summary.unmatched")), "摘要应给出未对齐条数");
    }

    @Test
    void 渲染输出里没有emoji() {
        TokenRegistry tokens = TokenRegistry.load();
        String rendered = renderer(tokens).render(sample(), 0, 2, 160);
        assertEquals(0, countEmoji(rendered), "终端画面不应出现 emoji 当图标：\n" + rendered);
    }

    @Test
    void 渲染入参是快照不受引擎后续改动影响() {
        DiffRow row = new DiffRow();
        row.diffId = "D1";
        row.diffType = "数量差";
        row.drugText = "阿莫西林胶囊";
        row.drugCode = "YP000123";
        row.quantityHis = "";
        row.quantityLedger = "240 粒";
        row.quantityVendor = "10 盒";
        row.unit = "盒";
        row.batchNo = "SAMPLE-BATCH-A01";
        row.basisRule = "R1";
        row.basisClause = "依据条款";
        row.sourceFile = "tests/samples/vendor-settlement.csv";
        row.sourceRowNo = "2";
        row.sourceQuote = "原文片段";
        row.verdict = "硬差异";

        DiffRowView view = DiffRowView.of(row);
        row.drugText = "被改掉的药名";
        row.quantityLedger = "999 盒";

        assertEquals("阿莫西林胶囊", view.drugText(), "视图应是取快照那一刻的值");
        assertEquals("240", view.ledgerQuantity(), "视图应是取快照那一刻的数量");
        assertEquals("粒", view.ledgerUnit());
        assertEquals("盒", view.vendorUnit());
        assertEquals("粒→盒", view.unitPair(), "两侧单位不同应写成「台账→结算」");
    }

    @Test
    void 差异视图能从差异行拆出数量与单位() {
        DiffRow row = new DiffRow();
        row.quantityLedger = "240 粒";
        row.quantityVendor = "10 盒";
        DiffRowView view = DiffRowView.of(row);
        assertEquals("240", view.ledgerQuantity());
        assertEquals("粒", view.ledgerUnit());
        assertEquals("10", view.vendorQuantity());
        assertEquals("盒", view.vendorUnit());
        assertEquals("240 粒", view.ledgerQuantityText());
        assertEquals("10 盒", view.vendorQuantityText());
        assertNotEquals(view.ledgerQuantity(), view.vendorQuantity());
    }

    @Test
    void 显示宽度按全角计两列() {
        assertEquals(12, TextWidth.of("阿莫西林胶囊"), "一个汉字占两列");
        assertEquals(3, TextWidth.of("ABC"), "半角字符占一列");
        assertEquals(12, TextWidth.of("㐀蒿鳖软胶囊"), "生僻字也按全角计两列");
        assertEquals(5, TextWidth.of("粒→盒"), "箭头占一列");
        assertEquals(0, TextWidth.of(null));
    }

    /** 统计 emoji（扩展象形符号区与常见表情区） */
    private int countEmoji(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if ((cp >= 0x1F300 && cp <= 0x1FAFF) || (cp >= 0x1F000 && cp <= 0x1F2FF)
                    || (cp >= 0x2600 && cp <= 0x27BF)) {
                count++;
            }
        }
        return count;
    }
}
