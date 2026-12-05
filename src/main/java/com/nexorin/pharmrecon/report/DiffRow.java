package com.nexorin.pharmrecon.report;

/**
 * 一条差异行：差异表每一行都要能回答三个问题——
 * 差在哪（差异口径）、依据是什么（规则号 + 条款）、去哪看（来源文件 + 行号 + 原文片段）。
 */
public class DiffRow {

    /** 差异号：同业务日期重跑不变 */
    public String diffId;
    /** 差异类型：数量差 / 单位换算差 */
    public String diffType;
    /** 药名（原文） */
    public String drugText;
    /** 院内药品编码 */
    public String drugCode;
    /** HIS 侧数量（本轮未接入，留空） */
    public String quantityHis;
    /** 台账侧数量 */
    public String quantityLedger;
    /** 结算单侧数量 */
    public String quantityVendor;
    /** 计量单位 */
    public String unit;
    /** 批号 */
    public String batchNo;
    /** 规则号 */
    public String basisRule;
    /** 依据（文件 + 文号 + 条款） */
    public String basisClause;
    /** 来源文件 */
    public String sourceFile;
    /** 来源行号 */
    public String sourceRowNo;
    /** 来源原文片段 */
    public String sourceQuote;
    /** 结论：硬差异 / 待确认 */
    public String verdict;

    @Override
    public String toString() {
        return diffId + " " + diffType + " " + drugText + " " + basisRule;
    }
}
