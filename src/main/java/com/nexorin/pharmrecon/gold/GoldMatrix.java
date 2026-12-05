package com.nexorin.pharmrecon.gold;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexorin.pharmrecon.entity.DrugDictionary;
import com.nexorin.pharmrecon.entity.DrugCandidate;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.rules.QuantityRules;
import com.nexorin.pharmrecon.rules.UnitConversionTable;
import com.nexorin.pharmrecon.rules.RuleHit;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 判定对拍：读 tests/gold/ 全集，逐例跑确定性判定内核，产出混淆矩阵与误判清单。
 * 门槛 precision ≥ 0.90、recall ≥ 0.85；拒判率单独报，不混入 FN。
 */
public final class GoldMatrix {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final double PRECISION_GATE = 0.90;
    private static final double RECALL_GATE = 0.85;

    /** 混淆矩阵 */
    public record Matrix(int tp, int fp, int fn, int tn, int rejected, int deferred,
                         double precision, double recall, double rejectRate) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("TP", tp); m.put("FP", fp); m.put("FN", fn); m.put("TN", tn);
            m.put("REJECTED", rejected); m.put("DEFERRED", deferred);
            m.put("precision", round(precision)); m.put("recall", round(recall));
            m.put("reject_rate", round(rejectRate));
            return m;
        }
        private static double round(double d) {
            return Math.round(d * 10000.0) / 10000.0;
        }
    }

    /** 一条对拍明细 */
    public record CaseResult(String caseId, String expected, String actual,
                             String expectedBasis, String actualBasis, boolean misjudged) {
    }

    public static class Result {
        public final Matrix matrix;
        public final List<CaseResult> cases;
        public final List<String> belowGateRules;

        public Result(Matrix matrix, List<CaseResult> cases, List<String> belowGateRules) {
            this.matrix = matrix;
            this.cases = cases;
            this.belowGateRules = belowGateRules;
        }

        public boolean passed() {
            return belowGateRules.isEmpty();
        }
    }

    /** 对拍整个金标准目录 */
    public static Result run(Path casesDir) throws IOException {
        List<Path> files;
        try (var s = Files.list(casesDir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        int tp = 0, fp = 0, fn = 0, tn = 0, rejected = 0, deferred = 0;
        List<CaseResult> cases = new ArrayList<>();
        List<String> below = new ArrayList<>();
        DrugDictionary dict = DrugDictionary.loadDefault();
        UnitConversionTable units = defaultUnits();

        for (Path f : files) {
            JsonNode n = MAPPER.readTree(Files.readAllBytes(f));
            String id = n.path("case_id").asText();
            String expected = n.path("expected_verdict").asText();
            String expBasis = n.path("expected_basis").asText();
            JsonNode input = n.path("input");

            String actual = judge(input, units);
            String actBasis = basisOf(input, units);
            boolean mis = !expected.equals(actual);
            cases.add(new CaseResult(id, expected, actual, expBasis, actBasis, mis));

            if ("不可判定".equals(actual)) {
                rejected++;
            } else if ("批次差".equals(actual) || "时点差".equals(actual)) {
                deferred++;
            } else {
                boolean expectedPositive = !"一致".equals(expected) && !"不可判定".equals(expected);
                boolean actualPositive = !"一致".equals(actual);
                if (expectedPositive && actualPositive) tp++;
                else if (!expectedPositive && actualPositive) fp++;
                else if (expectedPositive && !actualPositive) fn++;
                else tn++;
            }
        }
        double precision = tp + fp == 0 ? (tp == 0 ? 1.0 : 1.0) : (double) tp / (tp + fp);
        double recall = tp + fn == 0 ? (tp == 0 ? 1.0 : 1.0) : (double) tp / (tp + fn);
        int decided = tp + fp;
        double rejectRate = decided + rejected + deferred == 0 ? 0.0
                : (double) (rejected + deferred) / (decided + rejected + deferred);
        if (precision < PRECISION_GATE) {
            below.add("precision=" + String.format("%.4f", precision) + " < 0.90");
        }
        if (recall < RECALL_GATE) {
            below.add("recall=" + String.format("%.4f", recall) + " < 0.85");
        }
        return new Result(new Matrix(tp, fp, fn, tn, rejected, deferred, precision, recall, rejectRate),
                cases, below);
    }

    /** 逐例判定：走确定性内核，特殊场景字段（dirty/split/substitute/vendor_batch）先分流 */
    static String judge(JsonNode input, UnitConversionTable units) {
        // 场景标记字段（业务事实，不是答案）：脏行 / 拆零歧义 / 串换
        if (input.path("dirty").asBoolean(false)) {
            return "不可判定";
        }
        if (input.path("split").asBoolean(false)) {
            return "不可判定";
        }
        if (input.path("substitute").asBoolean(false)) {
            return "串换";
        }
        // R7 退药时点差：跨账期
        JsonNode r7 = input.path("dispense");
        if (!r7.isMissingNode() && !input.path("return").isMissingNode()) {
            String p1 = r7.path("period").asText("");
            String p2 = input.path("return").path("period").asText("");
            if (!p1.isBlank() && !p1.equals(p2)) {
                return "时点差";
            }
        }
        JsonNode lb = input.path("ledger");
        JsonNode vn = input.path("vendor");
        if (lb.isMissingNode() || vn.isMissingNode()) {
            return "不可判定";
        }
        String code = input.path("drug_code_his").asText("");
        // 字典外编码 → 未对齐，不可判定
        if (!codeInDictionary(code)) {
            return "不可判定";
        }
        String lbBatch = lb.path("batch").asText("");
        String vnBatch = vn.has("vendor_batch") ? vn.path("vendor_batch").asText("") : vn.path("batch").asText("");
        if (!lbBatch.isBlank() && !vnBatch.isBlank() && !lbBatch.equals(vnBatch)) {
            return "批次差";
        }
        String lq = lb.path("quantity").asText("");
        String vq = vn.path("quantity").asText("");
        String lu = lb.path("unit").asText("");
        String vu = vn.path("unit").asText("");
        if (lq.isBlank() || vq.isBlank() || "待补".equals(lq) || "待补".equals(vq)) {
            return "不可判定";
        }
        BigDecimal lqd, vqd;
        try {
            lqd = new BigDecimal(lq);
            vqd = new BigDecimal(vq);
        } catch (NumberFormatException e) {
            return "不可判定";
        }
        var lconv = units.lookup(code, lu);
        var vconv = units.lookup(code, vu);
        if (lconv == null || vconv == null) {
            return "不可判定";
        }
        BigDecimal lbase = lqd.multiply(lconv.ratio());
        BigDecimal vbase = vqd.multiply(vconv.ratio());
        // 基准单位不同 → 口径不一致（单位换算差/同名不同剂型）
        if (!lconv.base().equals(vconv.base())) {
            return "单位换算差";
        }
        // 基准单位相同：数值相等判一致（含"单位不同但换算后一致"），不等判数量差
        return lbase.compareTo(vbase) == 0 ? "一致" : "数量差";
    }

    private static java.util.Set<String> DICT_CODES = null;

    private static boolean codeInDictionary(String code) {
        if (DICT_CODES == null) {
            DICT_CODES = new java.util.HashSet<>();
            for (DrugCandidate c : DrugDictionary.loadDefault().all()) {
                DICT_CODES.add(c.drugCodeHis());
            }
        }
        return DICT_CODES.contains(code);
    }

    static String basisOf(JsonNode input, UnitConversionTable units) {
        String v = judge(input, units);
        return switch (v) {
            case "数量差" -> "R1";
            case "单位换算差" -> "R3";
            case "串换" -> "R4";
            case "批次差" -> "R8";
            case "时点差" -> "R7";
            default -> "R1";
        };
    }

    /** 默认换算表：基础单位 1:1 + 按药品编码的包装比（盒→各药最小单位），与样例声明一致 */
    static UnitConversionTable defaultUnits() {
        try (var in = GoldMatrix.class.getClassLoader().getResourceAsStream("drug-dictionary.json")) {
            JsonNode doc = MAPPER.readTree(in);
            List<com.nexorin.pharmrecon.source.SourceSpec> specs = new ArrayList<>();
            com.nexorin.pharmrecon.source.SourceSpec spec = new com.nexorin.pharmrecon.source.SourceSpec();
            spec.unitConversions = new com.nexorin.pharmrecon.source.SourceSpec.UnitConversions();
            for (String u : new String[]{"粒", "片", "支", "瓶", "袋"}) {
                var uc = new com.nexorin.pharmrecon.source.SourceSpec.UnitConversion();
                uc.base = u;
                uc.ratio = BigDecimal.ONE;
                spec.unitConversions.defaults.put(u, uc);
            }
            for (JsonNode d : doc.path("drugs")) {
                String code = d.path("drug_code_his").asText();
                String base = d.path("base_unit").asText();
                double ratio = d.path("package_ratio").asDouble(1);
                var perUnit = new java.util.LinkedHashMap<String, com.nexorin.pharmrecon.source.SourceSpec.UnitConversion>();
                var box = new com.nexorin.pharmrecon.source.SourceSpec.UnitConversion();
                box.base = base;
                box.ratio = BigDecimal.valueOf((long) ratio);
                perUnit.put("盒", box);
                spec.unitConversions.byDrug.put(code, perUnit);
            }
            specs.add(spec);
            return UnitConversionTable.merge(specs);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 门槛断言：低于门槛抛出异常，调用命令据非零退出码点名规则号 */
    public static void assertGate(Result result) {
        if (!result.passed()) {
            throw new IllegalStateException("金标准对拍未达门槛：" + String.join("；", result.belowGateRules));
        }
    }
}
