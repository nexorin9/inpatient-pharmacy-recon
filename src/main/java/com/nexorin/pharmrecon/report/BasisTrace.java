package com.nexorin.pharmrecon.report;

/**
 * 依据溯源链（id38）：规则号 → 依据文号 + 条款 → 来源文件 + 行号 + 原文片段。
 * 校验器（BasisChainValidator）负责拦断裂，本类负责把链路建起来并写进导出包。
 */
public final class BasisTrace {

    private final String traceId;
    private final String ruleId;
    private final String basisClause;
    private final String sourceFile;
    private final String sourceRowNo;
    private final String sourceQuote;

    public BasisTrace(String traceId, String ruleId, String basisClause,
                      String sourceFile, String sourceRowNo, String sourceQuote) {
        this.traceId = traceId;
        this.ruleId = ruleId;
        this.basisClause = basisClause;
        this.sourceFile = sourceFile;
        this.sourceRowNo = sourceRowNo;
        this.sourceQuote = sourceQuote;
    }

    /** 从差异行构造链路 */
    public static BasisTrace of(DiffRow row) {
        return new BasisTrace("T-" + row.diffId, row.basisRule, row.basisClause,
                row.sourceFile, row.sourceRowNo, row.sourceQuote);
    }

    /** 原文片段截取：超长按上限截断并标注省略 */
    public static String quote(String raw, int maxLength) {
        if (raw == null) {
            return "";
        }
        if (raw.length() <= maxLength) {
            return raw;
        }
        return raw.substring(0, Math.max(0, maxLength - 1)) + "…";
    }

    /** 可解引用：给定链路编号反查三处（这里以文本形式返回，供差异说明列出） */
    public String dereference() {
        return traceId + "：差异行 " + traceId.substring(2)
                + " → 规则 " + ruleId + " → 依据「" + basisClause + "」"
                + " → 来源 " + sourceFile + ":" + sourceRowNo + " → 原文「" + sourceQuote + "」";
    }

    public String traceId() {
        return traceId;
    }

    public String ruleId() {
        return ruleId;
    }
}
