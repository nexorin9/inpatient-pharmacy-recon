package com.nexorin.pharmrecon.rules;

import com.nexorin.pharmrecon.model.DrugMovement;

import java.time.LocalDate;
import java.util.Objects;

/**
 * 第三档不可判定分支：R7 退药时点差 / R8 批次差 → DEFERRED 待确认，
 * R5 超量开药只做比值标记，R6 追溯登记义务按类别分级。
 * DEFERRED 不进 diff-table.csv 硬差异统计，只进 unmatched-manual.csv。
 */
public final class DeferredRules {

    /** DEFERRED 判定结果 */
    public record Deferred(String ruleId, String label, String reason) {
    }

    /** R7 退药时点差：同流水号下退药日期≠发药日期且跨结算账期 */
    public static Deferred timeGap(DrugMovement dispense, DrugMovement ret, String periodA, String periodB) {
        if (dispense == null || ret == null || dispense.eventTime() == null || ret.eventTime() == null) {
            return null;
        }
        if (!Objects.equals(dispense.sourceDocNo(), ret.sourceDocNo())) {
            return null;
        }
        LocalDate d1 = dispense.eventTime().toLocalDate();
        LocalDate d2 = ret.eventTime().toLocalDate();
        if (d1.equals(d2)) {
            return null;
        }
        boolean crossPeriod = periodA != null && periodB != null && !periodA.equals(periodB);
        if (!crossPeriod) {
            return null;
        }
        return new Deferred("R7", "时点差（待确认）",
                "发药 " + d1 + "、退药 " + d2 + " 跨结算账期；无官方条款直接支撑，进待确认清单");
    }

    /** R8 批次差：批号字符串不一致（双方都空视为一致，仅一方有即命中） */
    public static Deferred batchDiff(DrugMovement ledger, DrugMovement vendor) {
        String a = ledger.batchNo();
        String b = vendor.batchNo();
        boolean aEmpty = a == null || a.isBlank();
        boolean bEmpty = b == null || b.isBlank();
        if (aEmpty && bEmpty) {
            return null;
        }
        if (!aEmpty && !bEmpty && a.equals(b)) {
            return null;
        }
        return new Deferred("R8", "批次差（待确认）",
                "批号不一致（台账 " + (aEmpty ? "空" : a) + " / 结算 " + (bEmpty ? "空" : b)
                        + "）；442号令仅要求专册登记与追溯，不含批号一致性判定口径，进待确认清单");
    }

    /** R5 超量开药：比值超阈值即标记，不写违规结论，定性留药师 */
    public static String ratioMark(double dispenseQty, double orderQty, double threshold) {
        if (orderQty <= 0) {
            return null;
        }
        double ratio = dispenseQty / orderQty;
        return ratio > threshold
                ? "发药量/医嘱量 = " + String.format("%.2f", ratio) + " 超阈值 " + threshold + "（仅标记，定性留药师）"
                : null;
    }

    /** R6 追溯登记义务：仅麻精与第一类精神药品适用，其余不适用 */
    public static String traceability(String drugCategory) {
        if (drugCategory == null) {
            return "类别缺失，是否应报需药事确认";
        }
        if (drugCategory.contains("麻醉") || drugCategory.contains("第一类精神")) {
            return "适用：442号令第四十一条处方专册登记 + 第四十八条专用账册";
        }
        return "不适用：仅麻精与第一类精神药品需专册登记";
    }
}
