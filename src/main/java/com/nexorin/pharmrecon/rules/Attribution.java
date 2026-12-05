package com.nexorin.pharmrecon.rules;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 差异二次归因：把一条数量差拆到单位贡献 / 批次贡献 / 时点贡献三项，
 * 给出各自百分比与判定依据行。归因不改变「是否差异」的判定，只改变差异行上的归因字段。
 * 口径：换算比缺失或时间信息缺失时对应项记为不可归因，不做百分比摊派。
 */
public final class Attribution {

    /** 单条贡献：百分比（0-100）或不可归因 */
    public record Contribution(String kind, Integer percent, String basis) {
        public boolean attributable() {
            return percent != null;
        }
    }

    /** 归因结果 */
    public record Result(Contribution unit, Contribution batch, Contribution time) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("unit_contribution", unit.percent() == null ? "不可归因" : unit.percent() + "%");
            m.put("unit_basis", unit.basis());
            m.put("batch_contribution", batch.percent() == null ? "不可归因" : batch.percent() + "%");
            m.put("batch_basis", batch.basis());
            m.put("time_contribution", time.percent() == null ? "不可归因" : time.percent() + "%");
            m.put("time_basis", time.basis());
            return m;
        }
    }

    /**
     * @param unitRatioMissing 单位换算比是否缺失
     * @param unitsDiffer      单位口径是否不同
     * @param batchDiff        批号是否不一致
     * @param timeDiff         是否跨账期（时间）
     */
    public Result attribute(boolean unitRatioMissing, boolean unitsDiffer,
                            boolean batchDiff, boolean timeDiff) {
        Contribution unit;
        if (unitRatioMissing) {
            unit = new Contribution("单位", null, "换算比缺失，不可归因");
        } else {
            unit = new Contribution("单位", unitsDiffer ? 100 : 0,
                    "单位口径" + (unitsDiffer ? "不同，按包装比换算" : "一致"));
        }
        Contribution batch = new Contribution("批次", batchDiff ? 100 : 0,
                "批号" + (batchDiff ? "不一致" : "一致"));
        Contribution time = new Contribution("时点", timeDiff ? 100 : 0,
                "业务时间" + (timeDiff ? "跨账期" : "同账期"));
        return new Result(unit, batch, time);
    }

    /** 三项都缺失时的便捷构造（纯不可归因） */
    public static Result allUnknown() {
        return new Result(
                new Contribution("单位", null, "换算比与时间信息缺失"),
                new Contribution("批次", null, "批号信息缺失"),
                new Contribution("时点", null, "时间信息缺失"));
    }
}
