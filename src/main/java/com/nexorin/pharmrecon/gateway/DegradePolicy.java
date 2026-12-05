package com.nexorin.pharmrecon.gateway;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 降级路径（id43）：模型不可用时把归并切到确定性基线（精确码 + 后缀剥离），
 * 标记本次运行处于降级态；未对齐项全量进 unmatched-manual.csv；降级运行不推进写回状态。
 */
public final class DegradePolicy {

    /** 降级决策 */
    public record Decision(boolean degraded, String reason, int affectedItems, String writeBackPolicy) {
        public static Decision normal() {
            return new Decision(false, null, 0, "允许人工勾选后写回");
        }
    }

    /** 模型不可达 → 降级 */
    public static Decision degrade(String modelErrorCode, int unmatchedCount) {
        return new Decision(true,
                "模型不可达（" + (modelErrorCode == null ? "unknown" : modelErrorCode)
                        + "），退回精确码对齐，未做语义归并",
                unmatchedCount,
                "拒绝写回：降级产物须人工复核，submit 拒绝执行");
    }

    /** 降级态写回闸门：降级运行一律拒绝写回 */
    public static boolean allowWriteBack(Decision decision) {
        return decision != null && !decision.degraded();
    }

    /** 降级态 manifest 记录（只增不改的字段） */
    public Map<String, Object> toManifest(Decision decision) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("degraded", decision.degraded());
        m.put("reason", decision.reason() == null ? "" : decision.reason());
        m.put("affected_items", decision.affectedItems());
        m.put("write_back_blocked", !allowWriteBack(decision));
        return m;
    }
}
