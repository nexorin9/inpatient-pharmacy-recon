package com.nexorin.pharmrecon.rules;

import com.nexorin.pharmrecon.model.DrugMovement;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 拆零发药一对多展开与跨批次拆分归属收敛：药品码 + 批号 + 时间窗三重收敛。
 * 不唯一即拒绝归并转人工，绝不按「取第一条」糊过去。
 * 依据 442号令第四十一条 + 处方管理办法第三十七条。
 */
public final class SplitExpand {

    /** 归属结果 */
    public record Outcome(DrugMovement matched, boolean unique, String reason) {
    }

    /**
     * 三重收敛：从候选集里找药品码 + 批号 + 时间窗都吻合的唯一一条。
     * @param windowMinutes 时间窗（分钟），取自来源声明的账期
     */
    public Outcome converge(DrugMovement source, List<DrugMovement> candidates, int windowMinutes) {
        if (candidates.isEmpty()) {
            return new Outcome(null, false, "候选为空，归属不明转人工");
        }
        List<DrugMovement> hits = new ArrayList<>();
        for (DrugMovement c : candidates) {
            if (!same(source.drugCodeHis(), c.drugCodeHis())) {
                continue;
            }
            if (!same(source.batchNo(), c.batchNo())) {
                continue;
            }
            if (!withinWindow(source.eventTime(), c.eventTime(), windowMinutes)) {
                continue;
            }
            hits.add(c);
        }
        if (hits.size() == 1) {
            return new Outcome(hits.get(0), true, "药品码+批号+时间窗唯一归属");
        }
        if (hits.isEmpty()) {
            return new Outcome(null, false, "三重收敛后无候选，归属不明转人工");
        }
        return new Outcome(null, false, "三重收敛后仍有 " + hits.size() + " 个候选，歧义拒绝归并转人工");
    }

    private boolean same(String a, String b) {
        if (a == null || a.isBlank()) {
            return b == null || b.isBlank();
        }
        return a.equals(b);
    }

    private boolean withinWindow(LocalDateTime a, LocalDateTime b, int windowMinutes) {
        if (a == null || b == null) {
            return false;
        }
        return Math.abs(Duration.between(a, b).toMinutes()) <= windowMinutes;
    }
}
