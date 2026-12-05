package com.nexorin.pharmrecon.rules;

import java.math.BigDecimal;

/**
 * 一条包装换算：1 源单位 = ratio 最小计量单位。
 * 包装比缺失时<b>不猜</b>——查不到换算即判不可判定。
 */
public record UnitConversion(String unit, String base, BigDecimal ratio) {
}
