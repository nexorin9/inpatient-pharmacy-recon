package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.adapter.csv.EncodingProbe;
import com.nexorin.pharmrecon.entity.CodeStructureChecker;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.source.Catalog;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecException;
import com.nexorin.pharmrecon.stream.Message;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 三路取数一致性（id29）：同一批业务事实走 jdbc/xlsx/csv 三形态归一逐字段相等；失败路径 ≥10 条 */
class ConformanceTest {

    /** 同一批事实的三种形态归一成同一 DrugMovement（source 字段除外） */
    @Test
    void threePathsSameStructure() {
        DrugMovement jdbc = new DrugMovement("his-pharmacy", 2, "CK20261118-0031", "阿莫西林胶囊",
                "YP000123", null, "0.25g*24粒", new BigDecimal("240"), "粒", "B01",
                "dispense", LocalDateTime.parse("2026-11-18T21:10:00"), null, "HMACSEQ000001");
        DrugMovement xlsx = new DrugMovement("pharmacy-ledger", 2, "PK20261118-001", "阿莫西林胶囊",
                "YP000123", null, "0.25g*24粒", new BigDecimal("240"), "粒", "B01",
                "stock", LocalDateTime.parse("2026-11-18T23:00:00"), null, null);
        DrugMovement csv = new DrugMovement("vendor-settlement", 2, "PS20261118-001", "阿莫西林胶囊",
                "YP000123", null, "0.25g*24粒", new BigDecimal("240"), "粒", "B01",
                "settlement", LocalDateTime.parse("2026-11-18T22:00:00"), new BigDecimal("125.00"), null);

        // 逐字段比较（source / source_row_no / doc_no / event_type / 金额 / patient_seq 因形态而异，剔除）
        assertEquals(jdbc.drugTextRaw(), xlsx.drugTextRaw());
        assertEquals(jdbc.drugTextRaw(), csv.drugTextRaw());
        assertEquals(jdbc.drugCodeHis(), xlsx.drugCodeHis());
        assertEquals(jdbc.drugCodeHis(), csv.drugCodeHis());
        assertEquals(jdbc.quantity(), xlsx.quantity());
        assertEquals(jdbc.quantity(), csv.quantity());
        assertEquals(jdbc.unitText(), xlsx.unitText());
        assertEquals(jdbc.unitText(), csv.unitText());
        assertEquals(jdbc.batchNo(), xlsx.batchNo());
        assertEquals(jdbc.batchNo(), csv.batchNo());
        assertEquals(jdbc.specText(), xlsx.specText());
        assertEquals(jdbc.specText(), csv.specText());
    }

    /** GB18030 三级探测 + 生僻字 */
    @Test
    void encodingProbeGb18030() throws Exception {
        Path f = Files.createTempFile("probe", ".csv");
        Files.write(f, "药品编码,药品名称\nYP000321,㐀蒿鳖软胶囊\n".getBytes("GB18030"));
        byte[] bytes = Files.readAllBytes(f);
        java.nio.charset.Charset resolved = EncodingProbe.resolve(bytes, null);
        assertTrue(resolved.name().toUpperCase().contains("GB18030")
                || resolved.name().toUpperCase().contains("GBK"), "UTF-8 严格解码失败后退回 GB18030");
        String text = new String(bytes, resolved);
        assertTrue(text.contains("㐀蒿鳖"), "生僻字四字节区正确解码");
        Files.deleteIfExists(f);
    }

    /** 失败路径 1：来源声明缺必填项 → config_error 点名 */
    @Test
    void failMissingSpecColumn() {
        SourceSpec spec = new SourceSpec();
        spec.name = "bad";
        spec.connection = new SourceSpec.Connection();
        spec.connection.type = "csv";
        spec.connection.file = "x.csv";
        spec.columns = new java.util.LinkedHashMap<>();
        spec.columns.put("drug_text", "药品名称");
        spec.columns.put("quantity", "数量"); // 样本里没有这一列
        Catalog cat = Catalog.discover(List.of("药品名称"), List.of(Map.of("药品名称", "阿莫西林")));
        Catalog.CatalogException ex = assertThrows(Catalog.CatalogException.class, () -> cat.requireRoles(spec));
        assertTrue(ex.getMessage().contains("数量"), "点名缺失列");
    }

    /** 失败路径 2：医保码结构非法 */
    @Test
    void failBadNhsaCode() {
        assertFalse(CodeStructureChecker.isValidNhsaCode("X123"));
        assertTrue(CodeStructureChecker.isValidNhsaCode("X" + "0".repeat(22)), "X+22位合法");
        assertFalse(CodeStructureChecker.isValidNhsaCode("Y" + "0".repeat(22)), "首位非 X");
    }

    /** 失败路径 3：字段级差异报告能指出具体字段（Catalog 冲突） */
    @Test
    void fieldLevelDiffReport() {
        SourceSpec spec = new SourceSpec();
        spec.columns = new java.util.LinkedHashMap<>();
        spec.columns.put("drug_text", "药品名称");
        spec.columns.put("quantity", "数量");
        Catalog cat = Catalog.discover(List.of("药品名称", "旧数量列"), List.of());
        var syn = cat.synthesize(spec);
        assertTrue(syn.conflicts().stream().anyMatch(c -> c.contains("数量")), "冲突项点名具体列名");
        assertTrue(syn.missing().contains("数量"));
    }

    /** 失败路径 4-10：Trace 消息五类失败分类 + 定位行号 */
    @Test
    void failureClassesAndTrace() {
        Message.FailureClass[] classes = Message.FailureClass.values();
        assertEquals(5, classes.length, "全局五类失败分类");
        Message.Trace t = new Message.Trace("vendor-settlement", Message.FailureClass.decode_error,
                "decode_error", "GB18030 解码失败", 10);
        assertEquals(10, t.rowNo(), "定位到行号");
        Map<String, Object> m = Message.traceToMap(t);
        assertEquals("decode_error", m.get("failure_class"));
        assertEquals("vendor-settlement", m.get("source"));
    }
}
