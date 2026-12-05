package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.rules.QuantityRules;
import com.nexorin.pharmrecon.rules.RuleHit;
import com.nexorin.pharmrecon.rules.UnitConversionTable;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 口径规则：数量差（R1）与单位换算差（R3）。 */
class QuantityRulesTest {

    private static final Path HOME = Paths.get("").toAbsolutePath().normalize();

    private UnitConversionTable units() {
        SourceSpec vendor = SourceSpecLoader.load(HOME.resolve("sources/vendor-settlement.json"));
        return UnitConversionTable.merge(List.of(vendor));
    }

    private DrugMovement movement(String code, String text, String unit, String qty) {
        return new DrugMovement("vendor-settlement", 2, "DOC-1", text, code, null, null,
                new BigDecimal(qty), unit, "BATCH-1", "settlement", null, null, null);
    }

    @Test
    void 单位相同数量不等判数量差() {
        RuleHit hit = QuantityRules.compare(
                movement("YP000456", "头孢曲松钠注射液", "支", "8"),
                movement("YP000456", "头孢曲松钠注射液", "支", "10"),
                units());
        assertNotNull(hit);
        assertEquals("R1", hit.ruleId());
        assertTrue(hit.basisClause().contains("第三十七条"));
    }

    @Test
    void 单位不同换算后一致判单位换算差() {
        RuleHit hit = QuantityRules.compare(
                movement("YP000123", "阿莫西林胶囊", "粒", "240"),
                movement("YP000123", "阿莫西林胶囊", "盒", "10"),
                units());
        assertNotNull(hit);
        assertEquals("R3", hit.ruleId());
        assertEquals("单位换算差", QuantityRules.diffType(hit.ruleId()));
        assertTrue(hit.basisClause().contains("改变计价单位多收费"));
    }

    @Test
    void 单位与数量都一致判无差异() {
        assertNull(QuantityRules.compare(
                movement("YP000888", "维生素C片", "片", "500"),
                movement("YP000888", "维生素C片", "片", "500"),
                units()));
    }

    @Test
    void 包装比缺失判不了不猜() {
        UnitConversionTable empty = UnitConversionTable.merge(List.of());
        assertNull(QuantityRules.compare(
                movement("YP000999", "未知药", "盒", "10"),
                movement("YP000999", "未知药", "盒", "12"),
                empty));
    }

    @Test
    void 基准单位不同判不了() {
        // 粒 与 支 换算后基准不同，不可比
        assertNull(QuantityRules.compare(
                movement("YP000123", "阿莫西林胶囊", "粒", "240"),
                movement("YP000123", "阿莫西林胶囊", "支", "10"),
                units()));
    }
}
