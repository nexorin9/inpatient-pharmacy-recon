package com.nexorin.pharmrecon.entity;

import java.math.BigDecimal;

/**
 * 包装换算：按来源声明的 unit_conversions 换算到最小计量单位。
 * 换算比缺失即判「不可判定」并转人工，不取默认比值。
 */
public final class UnitConverter {

    /** 换算结果：成功带值，失败带不可判定原因 */
    public record Result(BigDecimal value, String baseUnit, String undecidableReason) {
        public boolean ok() {
            return undecidableReason == null;
        }
    }

    /**
     * @param ratio  换算比（1 源单位 = ratio 最小单位），null 表示缺失
     * @param base   最小计量单位
     */
    public static Result convert(BigDecimal quantity, BigDecimal ratio, String base, String unit) {
        if (quantity == null) {
            return new Result(null, base, "数量缺失");
        }
        if (ratio == null) {
            return new Result(null, base, "包装比缺失（单位 " + unit + "），不可判定，不取默认值");
        }
        if (base == null || base.isBlank()) {
            return new Result(null, null, "最小计量单位缺失，不可判定");
        }
        return new Result(quantity.multiply(ratio), base, null);
    }
}
