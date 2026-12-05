package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.adapter.SourceReadResult;
import com.nexorin.pharmrecon.adapter.csv.CsvSettlementSource;
import com.nexorin.pharmrecon.adapter.xlsx.XlsxLedgerSource;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.report.DiffRow;
import com.nexorin.pharmrecon.report.DiffTableWriter;
import com.nexorin.pharmrecon.rules.QuantityRules;
import com.nexorin.pharmrecon.rules.RuleHit;
import com.nexorin.pharmrecon.rules.UnitConversionTable;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import com.nexorin.pharmrecon.util.Ids;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 竖切回归：真实形态输入 → 带依据的差异判定 → 落盘产物。
 * 这条链路是整个产品的主干，后面的模块都在它之上加深。
 */
class VerticalSliceTest {

    private static final Path HOME = Paths.get("").toAbsolutePath().normalize();

    private SourceSpec spec(String name) {
        return SourceSpecLoader.load(HOME.resolve("sources").resolve(name + ".json"));
    }

    @Test
    void 三源样例都能读出流水与脏行() {
        SourceSpec vendor = spec("vendor-settlement");
        SourceReadResult vendorResult = new CsvSettlementSource(vendor,
                HOME.resolve("tests/samples/vendor-settlement.csv")).read();
        assertEquals(7, vendorResult.movements.size(), "结算单应取到 7 条流水");
        assertEquals(2, vendorResult.problems.size(), "结算单应有 2 条脏行");
        assertEquals(9, vendorResult.problems.get(0).rowNo, "缺列行应定位到第 9 行");
        assertTrue(vendorResult.problems.get(0).reason.contains("缺列行"));
        assertEquals(10, vendorResult.problems.get(1).rowNo, "数量不可解析行应定位到第 10 行");
        assertTrue(vendorResult.logs.stream().anyMatch(l -> l.contains("合计行已跳过")));

        SourceSpec ledger = spec("pharmacy-ledger");
        SourceReadResult ledgerResult = new XlsxLedgerSource(ledger,
                HOME.resolve("tests/samples/pharmacy-ledger.xlsx")).read();
        assertEquals(7, ledgerResult.movements.size(), "台账应取到 7 条流水");
        assertEquals(1, ledgerResult.problems.size());
        assertEquals(10, ledgerResult.problems.get(0).rowNo, "脏行应定位到 Excel 第 10 行");
        assertTrue(ledgerResult.logs.stream().anyMatch(l -> l.contains("合计行已跳过")));
    }

    @Test
    void GB18030生僻字能正确解码() {
        SourceReadResult result = new CsvSettlementSource(spec("vendor-settlement"),
                HOME.resolve("tests/samples/vendor-settlement.csv")).read();
        boolean found = result.movements.stream()
                .anyMatch(m -> "㐀蒿鳖软胶囊".equals(m.drugTextRaw()));
        assertTrue(found, "GB18030 生僻字药名应被正确解码");
    }

    @Test
    void 竖切跑出带依据的差异并落盘() throws Exception {
        SourceSpec vendor = spec("vendor-settlement");
        SourceSpec ledger = spec("pharmacy-ledger");
        List<SourceSpec> specs = List.of(vendor, ledger);
        SourceReadResult vendorResult = new CsvSettlementSource(vendor,
                HOME.resolve("tests/samples/vendor-settlement.csv")).read();
        SourceReadResult ledgerResult = new XlsxLedgerSource(ledger,
                HOME.resolve("tests/samples/pharmacy-ledger.xlsx")).read();

        UnitConversionTable units = UnitConversionTable.merge(specs);
        Map<String, DrugMovement> ledgerByCode = new LinkedHashMap<>();
        for (DrugMovement m : ledgerResult.movements) {
            ledgerByCode.putIfAbsent(m.drugCodeHis(), m);
        }

        List<DiffRow> diffs = new ArrayList<>();
        for (DrugMovement v : vendorResult.movements) {
            DrugMovement l = ledgerByCode.get(v.drugCodeHis());
            if (l == null) {
                continue;
            }
            RuleHit hit = QuantityRules.compare(l, v, units);
            if (hit == null) {
                continue;
            }
            DiffRow row = new DiffRow();
            row.diffId = Ids.diffId("2026-11-18", v.source(), v.sourceRowNo(), hit.ruleId());
            row.diffType = QuantityRules.diffType(hit.ruleId());
            row.drugText = v.drugTextRaw();
            row.drugCode = v.drugCodeHis();
            row.quantityHis = "";
            row.quantityLedger = l.quantity().stripTrailingZeros().toPlainString();
            row.quantityVendor = v.quantity().stripTrailingZeros().toPlainString();
            row.unit = v.unitText();
            row.batchNo = v.batchNo();
            row.basisRule = hit.ruleId();
            row.basisClause = hit.basisClause();
            row.sourceFile = "tests/samples/vendor-settlement.csv";
            row.sourceRowNo = String.valueOf(v.sourceRowNo());
            row.sourceQuote = vendorResult.rawLines.get(v.sourceRowNo());
            row.verdict = "硬差异";
            diffs.add(row);
        }

        assertEquals(5, diffs.size(), "样例应跑出 5 条差异");
        assertTrue(diffs.stream().anyMatch(r -> "R1".equals(r.basisRule)), "应有数量差（R1）");
        assertTrue(diffs.stream().anyMatch(r -> "R3".equals(r.basisRule)), "应有单位换算差（R3）");
        for (DiffRow row : diffs) {
            assertNotNull(row.sourceRowNo);
            assertFalse(row.sourceRowNo.isBlank(), "每条差异必须带来源行号");
            assertNotNull(row.sourceQuote);
            assertFalse(row.sourceQuote.isBlank(), "每条差异必须带来源原文片段");
            assertFalse(row.basisClause.isBlank(), "每条差异必须带依据条款");
        }

        Path outDir = Files.createTempDirectory("pharm-recon-slice");
        Path csv = DiffTableWriter.write(outDir, diffs);
        assertTrue(Files.exists(csv));
        String text = new String(Files.readAllBytes(csv), StandardCharsets.UTF_8);
        assertTrue(text.startsWith("﻿" + String.join(",", DiffTableWriter.COLUMNS)),
                "差异表列头必须与契约一致且带 BOM");
        assertTrue(text.contains("R1"));
        assertTrue(text.contains("R3"));
    }

    @Test
    void 同业务日期重跑差异号不变() {
        String first = Ids.diffId("2026-11-18", "vendor-settlement", 3, "R1");
        String second = Ids.diffId("2026-11-18", "vendor-settlement", 3, "R1");
        assertEquals(first, second, "同一业务日期重跑差异号必须一致");
        assertFalse(first.equals(Ids.diffId("2026-11-19", "vendor-settlement", 3, "R1")));
    }
}
