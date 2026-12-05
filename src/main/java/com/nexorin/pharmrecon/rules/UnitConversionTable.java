package com.nexorin.pharmrecon.rules;

import com.nexorin.pharmrecon.source.SourceSpec;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 包装换算表：默认单位表 + 按药品编码的包装比（同一药品的「盒→粒」比值各药不同）。
 * 换算比缺失不取默认值，查不到即判不可判定。
 */
public class UnitConversionTable {

    private final Map<String, UnitConversion> defaults = new LinkedHashMap<>();
    private final Map<String, Map<String, UnitConversion>> byDrug = new LinkedHashMap<>();

    /** 把多份来源声明里的换算基准合并成一张表 */
    public static UnitConversionTable merge(List<SourceSpec> specs) {
        UnitConversionTable table = new UnitConversionTable();
        for (SourceSpec spec : specs) {
            if (spec.unitConversions == null) {
                continue;
            }
            for (Map.Entry<String, SourceSpec.UnitConversion> e : spec.unitConversions.defaults.entrySet()) {
                table.defaults.putIfAbsent(e.getKey(), toConversion(e.getKey(), e.getValue()));
            }
            for (Map.Entry<String, Map<String, SourceSpec.UnitConversion>> drug : spec.unitConversions.byDrug.entrySet()) {
                Map<String, UnitConversion> perUnit = table.byDrug.computeIfAbsent(drug.getKey(), k -> new LinkedHashMap<>());
                for (Map.Entry<String, SourceSpec.UnitConversion> e : drug.getValue().entrySet()) {
                    perUnit.putIfAbsent(e.getKey(), toConversion(e.getKey(), e.getValue()));
                }
            }
        }
        return table;
    }

    private static UnitConversion toConversion(String unit, SourceSpec.UnitConversion declared) {
        BigDecimal ratio = declared.ratio == null ? BigDecimal.ONE : declared.ratio;
        return new UnitConversion(unit, declared.base == null ? unit : declared.base, ratio);
    }

    /** 查换算：先按药品编码找包装比，再退回默认单位表；查不到返回 null */
    public UnitConversion lookup(String drugCode, String unit) {
        if (unit == null || unit.isBlank()) {
            return null;
        }
        if (drugCode != null) {
            Map<String, UnitConversion> perUnit = byDrug.get(drugCode);
            if (perUnit != null) {
                UnitConversion found = perUnit.get(unit);
                if (found != null) {
                    return found;
                }
            }
        }
        return defaults.get(unit);
    }

    /** 换算到最小计量单位；查不到换算比返回 null（判不可判定，不猜） */
    public BigDecimal toBase(String drugCode, String unit, BigDecimal quantity) {
        UnitConversion conversion = lookup(drugCode, unit);
        if (conversion == null || quantity == null) {
            return null;
        }
        return quantity.multiply(conversion.ratio());
    }

    /** 换算依据的一句话说明，供差异行与差异说明引用 */
    public String describe(String drugCode, String unit) {
        UnitConversion conversion = lookup(drugCode, unit);
        if (conversion == null) {
            return null;
        }
        return "1 " + conversion.unit() + " = " + conversion.ratio().stripTrailingZeros().toPlainString()
                + " " + conversion.base();
    }
}
