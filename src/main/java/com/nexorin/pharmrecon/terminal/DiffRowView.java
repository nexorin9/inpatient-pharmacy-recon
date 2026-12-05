package com.nexorin.pharmrecon.terminal;

import com.nexorin.pharmrecon.report.DiffRow;

import java.util.ArrayList;
import java.util.List;

/**
 * 渲染入参：一条差异的只读快照。
 *
 * <p>渲染层只认这个视图对象，不认引擎内部那些可变状态。理由很实在：
 * 差异行在判定、导出、人工确认三个环节之间会被反复改写，渲染层如果直接持有可变对象，
 * 画面就可能渲染出「算完又被改掉」的中间态。快照在进渲染层之前一次性定格，
 * 画面与导出包说的是同一件事。
 *
 * <p>数量字段在差异行里的口径是「数值 + 半角空格 + 单位」（如 {@code 240 粒}），
 * 这里拆成数值与单位两半：数值要右对齐，单位要单独成列。
 */
public record DiffRowView(
        /** 差异号 */
        String diffId,
        /** 差异类型（规范口径：数量差 / 单位换算差 / …） */
        String diffType,
        /** 药品名称（原文） */
        String drugText,
        /** 院内药品编码 */
        String drugCode,
        /** 台账侧数量（数值文本，不带单位） */
        String ledgerQuantity,
        /** 台账侧计量单位 */
        String ledgerUnit,
        /** 结算侧数量（数值文本，不带单位） */
        String vendorQuantity,
        /** 结算侧计量单位 */
        String vendorUnit,
        /** HIS 侧数量（HIS 只读视图接入前为空） */
        String hisQuantity,
        /** 批号 */
        String batchNo,
        /** 规则号 */
        String basisRule,
        /** 依据（文件 + 文号 + 条款） */
        String basisClause,
        /** 来源文件 */
        String sourceFile,
        /** 来源行号 */
        String sourceRowNo,
        /** 来源原文片段 */
        String sourceQuote,
        /** 结论：硬差异 / 待确认 */
        String verdict) {

    /** 从差异行取快照 */
    public static DiffRowView of(DiffRow row) {
        String[] ledger = splitQuantity(row.quantityLedger);
        String[] vendor = splitQuantity(row.quantityVendor);
        return new DiffRowView(
                row.diffId,
                row.diffType,
                row.drugText,
                row.drugCode,
                ledger[0],
                ledger[1],
                vendor[0],
                vendor[1],
                row.quantityHis,
                row.batchNo,
                row.basisRule,
                row.basisClause,
                row.sourceFile,
                row.sourceRowNo,
                row.sourceQuote,
                row.verdict);
    }

    /** 批量取快照 */
    public static List<DiffRowView> ofAll(List<DiffRow> rows) {
        List<DiffRowView> views = new ArrayList<>();
        for (DiffRow row : rows) {
            views.add(of(row));
        }
        return List.copyOf(views);
    }

    /**
     * 拆「数值 + 单位」。
     *
     * <p>口径：末位半角空格前是数值，末位半角空格后是单位；没有空格则整串是数值、单位为空。
     */
    static String[] splitQuantity(String raw) {
        if (raw == null) {
            return new String[]{"", ""};
        }
        String value = raw.trim();
        int gap = value.lastIndexOf(' ');
        if (gap < 0) {
            return new String[]{value, ""};
        }
        return new String[]{value.substring(0, gap).trim(), value.substring(gap + 1).trim()};
    }

    /**
     * 单位列口径：两侧单位相同只写一个，不同写成「台账→结算」。
     *
     * <p>单位换算差的关键就在这里——「240 粒」对「10 盒」，一眼要能看出两边口径不同。
     */
    public String unitPair() {
        String ledger = ledgerUnit == null ? "" : ledgerUnit;
        String vendor = vendorUnit == null ? "" : vendorUnit;
        if (ledger.isEmpty() && vendor.isEmpty()) {
            return "";
        }
        if (ledger.isEmpty()) {
            return vendor;
        }
        if (vendor.isEmpty()) {
            return ledger;
        }
        if (ledger.equals(vendor)) {
            return ledger;
        }
        return ledger + "→" + vendor;
    }

    /** 数量 + 单位；任一为空时不留多余空格 */
    public String ledgerQuantityText() {
        return join(ledgerQuantity, ledgerUnit);
    }

    /** 数量 + 单位；任一为空时不留多余空格 */
    public String vendorQuantityText() {
        return join(vendorQuantity, vendorUnit);
    }

    private static String join(String value, String unit) {
        String v = value == null ? "" : value;
        String u = unit == null ? "" : unit;
        if (v.isEmpty() && u.isEmpty()) {
            return "";
        }
        if (u.isEmpty()) {
            return v;
        }
        if (v.isEmpty()) {
            return u;
        }
        return v + " " + u;
    }
}
