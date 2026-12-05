package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.entity.*;
import com.nexorin.pharmrecon.gold.*;
import com.nexorin.pharmrecon.gateway.*;
import com.nexorin.pharmrecon.rules.*;
import com.nexorin.pharmrecon.stream.*;
import com.nexorin.pharmrecon.submit.*;
import com.nexorin.pharmrecon.audit.PrivacyGuard;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 判定内核与规则引擎的集中单测（覆盖 id3/4/5/18/19/20/21/22/23/24/25/41/42/43/46/47） */
class KernelTest {

    private final DrugDictionary dict = DrugDictionary.loadDefault();

    @Test
    void goldSchemaAndLeak() throws Exception {
        var s = GoldSchemaValidator.validateAll(Paths.get("tests/gold/cases"));
        assertTrue(s.total() >= 50, "金标准 ≥50 例");
        assertTrue(s.negativeRatio() >= 0.5, "负样本 ≥50%");
        assertTrue(GoldLeakCheck.check(Paths.get("tests/gold/cases"), Paths.get("tests/stress")).isEmpty(),
                "金标准与压力集无 input 指纹重复");
    }

    @Test
    void goldMatrixMeetsGate() throws Exception {
        var r = GoldMatrix.run(Paths.get("tests/gold/cases"));
        assertTrue(r.matrix.precision() >= 0.90, "precision ≥ 0.90");
        assertTrue(r.matrix.recall() >= 0.85, "recall ≥ 0.85");
        assertTrue(r.matrix.rejectRate() > 0, "拒判率单列且 >0");
        assertDoesNotThrow(() -> GoldMatrix.assertGate(r));
    }

    @Test
    void codesnhsaStructure() {
        assertTrue(CodeStructureChecker.isValidNhsaCode("XJ"+"0".repeat(21)));
        assertFalse(CodeStructureChecker.isValidNhsaCode("YJ"+"0".repeat(21)), "首位非 X");
        assertTrue(CodeStructureChecker.invalidReason(null).contains("缺位"));
        assertTrue(CodeStructureChecker.invalidReason("X123").contains("23"));
    }

    @Test
    void recallRankingDifferentSpecs() {
        DictionaryRecall recall = new DictionaryRecall(dict);
        var hits = recall.recall("阿莫西林胶囊");
        assertTrue(hits.size() >= 2, "同名不同规格召回为两个候选");
        var ranked = new CandidateRanker().rank("阿莫西林胶囊 0.25g*24粒", "0.25g*24粒", "胶囊", hits);
        assertEquals("YP000123", ranked.get(0).candidate().drugCodeHis(), "0.25g*24粒 排最前");
        assertTrue(recall.recall("字典里没有的药XYZ").isEmpty(), "字典外召回为空");
    }

    @Test
    void exactAndDegrade() {
        ExactCodeMatcher matcher = new ExactCodeMatcher(dict);
        assertNotNull(matcher.byHisCode("YP000123"));
        assertNull(matcher.byHisCode("YP_NOT_EXIST"));
        var d = DegradePolicy.degrade("transient_error", 3);
        assertTrue(d.degraded());
        assertFalse(DegradePolicy.allowWriteBack(d));
        assertFalse(DegradePolicy.Decision.normal().degraded());
    }

    @Test
    void deferredAndSubstitution() {
        assertNotNull(DeferredRules.batchDiff(
                mv("YP000123", "B01", "2026-11-18 21:00:00"),
                mv("YP000123", "B02", "2026-11-18 22:00:00")));
        assertNotNull(DeferredRules.batchDiff(
                mv("YP000123", "B01", "2026-11-18 21:00:00"),
                mv("YP000123", null, "2026-11-18 22:00:00")), "仅一方有批号命中");
        var bothEmpty = DeferredRules.batchDiff(mv("YP000123", null, "2026-11-18 21:00:00"), mv("YP000123", "", "2026-11-18 21:00:00"));
        assertNull(bothEmpty, "双方都空视为一致");
        assertNotNull(DeferredRules.timeGap(
                mv("YP000123", "B01", "2026-11-18 21:00:00", "CK1"),
                mv("YP000123", "B01", "2026-11-19 07:00:00", "CK1"), "202611", "202612"));
        assertNull(DeferredRules.ratioMark(120, 100, 1.5), "未超阈值不标记");
        assertNotNull(DeferredRules.ratioMark(200, 100, 1.5), "超阈值仅标记");
        assertTrue(DeferredRules.traceability("麻醉药品").contains("适用"));
        assertTrue(DeferredRules.traceability("普通药品").contains("不适用"));
    }

    @Test
    void attributionAndSplit() {
        var a = new Attribution().attribute(false, true, false, false);
        assertEquals(100, a.unit().percent());
        var u = Attribution.allUnknown();
        assertNull(u.unit().percent(), "三项都不可归因");
        var split = new SplitExpand();
        var src = mv("YP000123", "B01", "2026-11-18 21:00:00");
        var outcome = split.converge(src, List.of(mv("YP000123", "B01", "2026-11-18 21:10:00")), 30);
        assertTrue(outcome.unique());
        var ambiguous = split.converge(src, List.of(
                mv("YP000123", "B01", "2026-11-18 21:10:00"),
                mv("YP000123", "B01", "2026-11-18 21:15:00")), 30);
        assertFalse(ambiguous.unique(), "多解拒绝");
    }

    @Test
    void basisChainBreakCases() {
        BasisChainValidator v = new BasisChainValidator((f, r) -> r == 2 ? "原文" : null);
        assertThrows(BasisChainValidator.BasisChainException.class,
                () -> v.validate(new BasisChainValidator.Verdict("RX", "x", "f", 2, "q")), "规则号不在白名单");
        assertThrows(BasisChainValidator.BasisChainException.class,
                () -> v.validate(new BasisChainValidator.Verdict("R1", "不相关条款", "f", 2, "q")), "依据不符");
        assertThrows(BasisChainValidator.BasisChainException.class,
                () -> v.validate(new BasisChainValidator.Verdict("R1", "卫生部令第53号四查十对", "f", 99, "q")), "来源行不存在");
        assertDoesNotThrow(() -> v.validate(new BasisChainValidator.Verdict("R1", "卫生部令第53号四查十对", "f", 2, "q")));
    }

    @Test
    void structuredResponseRejectsOutOfCandidates() {
        var req = new ModelGateway.MergeRequest("阿莫西林胶囊", "盒", "10", List.of(
                new ModelGateway.MergeRequest.Candidate("YP000123", "阿莫西林胶囊", "", "胶囊", "0.25g*24粒", "24")));
        String outOf = "{\"choices\":[{\"message\":{\"content\":\"{\\\"matched_code\\\":\\\"YP999\\\",\\\"confidence\\\":0.9,\\\"evidence\\\":\\\"x\\\",\\\"reject_reason\\\":\\\"\\\"}\"}}]}";
        assertFalse(OpenAiCompatibleClient.parseResponse(outOf, req).accepted(), "越候选集编码拒绝");
        String noEvidence = "{\"choices\":[{\"message\":{\"content\":\"{\\\"matched_code\\\":\\\"YP000123\\\",\\\"confidence\\\":0.9,\\\"evidence\\\":\\\"\\\",\\\"reject_reason\\\":\\\"\\\"}\"}}]}";
        assertFalse(OpenAiCompatibleClient.parseResponse(noEvidence, req).accepted(), "evidence 空拒绝");
        String ok = "{\"choices\":[{\"message\":{\"content\":\"{\\\"matched_code\\\":\\\"YP000123\\\",\\\"confidence\\\":0.9,\\\"evidence\\\":\\\"名称规格一致\\\",\\\"reject_reason\\\":\\\"\\\"}\"}}]}";
        assertTrue(OpenAiCompatibleClient.parseResponse(ok, req).accepted());
        String body = OpenAiCompatibleClient.buildBody(req, "m");
        assertTrue(body.contains("json_schema") && body.contains("YP000123"), "请求体含 Schema 与候选");
    }

    @Test
    void messageFourTypesAndFold() {
        Message.Record r = new Message.Record("csv", 2, mv("YP000123", "B01", "2026-11-18 21:00:00"));
        Message.State s = new Message.State("csv", "k@9");
        Message.Log l = new Message.Log("csv", "INFO", "合计行跳过");
        Message.Trace t = new Message.Trace("csv", Message.FailureClass.decode_error, "decode_error", "坏行", 10);
        assertEquals("csv", r.source());
        assertEquals("k@9", s.watermark());
        assertEquals(Message.FailureClass.decode_error, t.failureClass());
        assertNotNull(l.message());
        MapperPipeline p = MapperPipeline.fromSpec(dictSpec());
        assertEquals("药品编码", p.sourceColumnOf("drug_code"), "内部字段回指来源列名");
    }

    @Test
    void confirmationGateAndStateMachine() {
        var conf = List.of(new ConfirmationLoader.Confirmation("D1", true, ""),
                new ConfirmationLoader.Confirmation("D2", false, ""));
        var gate = ConfirmationLoader.gate(conf, Set.of("D1", "D3"));
        assertEquals(1, gate.acceptedIds().size());
        assertEquals(1, gate.rejectedReasons().size(), "D2 不在已知集合→未知 id");
        var sm = new SubmitStateMachine();
        assertEquals(SubmitStateMachine.State.ACKED, sm.partialOrAck(3, 0));
        assertEquals(SubmitStateMachine.State.PARTIAL, sm.partialOrAck(3, 1));
        assertEquals(SubmitStateMachine.State.REPLAYABLE, sm.classifyFailure(503, false));
        assertEquals(SubmitStateMachine.State.REJECTED, sm.classifyFailure(401, false));
        assertThrows(IllegalStateException.class,
                () -> sm.transition(SubmitStateMachine.State.CONFIRMED, SubmitStateMachine.State.WRITTEN_BACK));
        assertEquals(SubmitStateMachine.State.CONFIRMED,
                sm.advanceDiffLevel(SubmitStateMachine.State.CONFIRMED, false), "超时停 CONFIRMED");
    }

    @Test
    void privacyAndRuleSet() {
        PrivacyGuard g = new PrivacyGuard("salt");
        String seq = g.patientSeq("2026-11-18", "12345678");
        assertEquals(12, seq.length());
        assertFalse(g.scan(List.of("已脱敏 " + seq)).stream().anyMatch(s -> s.contains("住院号")));
        assertTrue(g.scan(List.of("住院号 12345678901")).stream().anyMatch(s -> s.contains("住院号")));
        assertEquals(9, RuleSet.all().size());
        assertEquals(List.of("R7", "R8"), RuleSet.undecidableRules());
    }

    private com.nexorin.pharmrecon.source.SourceSpec dictSpec() {
        var spec = new com.nexorin.pharmrecon.source.SourceSpec();
        spec.columns = new java.util.LinkedHashMap<>();
        spec.columns.put("drug_code", "药品编码");
        spec.columns.put("drug_text", "药品名称");
        spec.columns.put("quantity", "数量");
        return spec;
    }

    private com.nexorin.pharmrecon.model.DrugMovement mv(String code, String batch, String time) {
        return mv(code, batch, time, "CK1");
    }

    private com.nexorin.pharmrecon.model.DrugMovement mv(String code, String batch, String time, String doc) {
        return new com.nexorin.pharmrecon.model.DrugMovement("csv", 2, doc, "阿莫西林胶囊", code, null,
                "0.25g*24粒", new BigDecimal("10"), "盒", batch, "settlement",
                java.time.LocalDateTime.parse(time.replace(' ', 'T')), null, null);
    }
}
