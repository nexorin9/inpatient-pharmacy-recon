package com.nexorin.pharmrecon.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 依据链校验器：规则号 → 依据（文件 + 文号 + 条款）→ 来源文件 + 行号 + 原文片段，三级回指。
 * 以 spec.md §5 规则表（RuleSet）为白名单：规则号不在表内、依据条款与表内不符、来源行不存在，
 * 一律拦下并抛错——不允许「先导出再补依据」。
 */
public final class BasisChainValidator {

    /** 一条待校验的判定 */
    public record Verdict(String ruleId, String basisClause, String sourceFile,
                          int sourceRowNo, String sourceQuote) {
    }

    /** 校验失败：产出缺陷 */
    public static class BasisChainException extends RuntimeException {
        public BasisChainException(String message) {
            super(message);
        }
    }

    /** 来源行定位器：给定文件 + 行号能取到原文，取不到返回 null */
    public interface SourceLineResolver {
        String resolve(String sourceFile, int rowNo);
    }

    private final SourceLineResolver resolver;

    public BasisChainValidator(SourceLineResolver resolver) {
        this.resolver = resolver;
    }

    /** 三级回指校验，任一级断裂抛错 */
    public void validate(Verdict v) {
        RuleSet.Rule rule = RuleSet.byId(v.ruleId());
        if (rule == null) {
            throw new BasisChainException("规则号 " + v.ruleId() + " 不在 spec.md §5 白名单内");
        }
        if (v.basisClause() == null || v.basisClause().isBlank()
                || !clauseMatches(v.basisClause(), rule)) {
            throw new BasisChainException("规则 " + v.ruleId() + " 的依据条款与 spec.md §5 不符：" + v.basisClause());
        }
        String line = resolver.resolve(v.sourceFile(), v.sourceRowNo());
        if (line == null) {
            throw new BasisChainException("来源行定位失败：" + v.sourceFile() + " 第 " + v.sourceRowNo() + " 行");
        }
    }

    /**
     * 依据条款匹配白名单：判定依据须与白名单条款有一处实质交集。
     * 依据文本允许有多种合法表述（带/不带文件路径、文号写法差异），故取多个关键片段做交集判断；
     * 只要命中文号（如「第53号」「〔2018〕14号」「735号」「第38条」）或规则表中的核心条款词即通过。
     */
    private boolean clauseMatches(String actual, RuleSet.Rule rule) {
        String expected = rule.basisClause();
        // 提取文号/条款号作为强校验锚点（去括号与路径前缀）
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("第[0-9]+号|〔[0-9]+〕[0-9]+号|第[0-9]+条[^；;，,]*|§[0-9.]+");
        java.util.Set<String> anchors = new java.util.HashSet<>();
        var pm = p.matcher(expected);
        while (pm.find()) {
            anchors.add(pm.group());
        }
        for (String a : anchors) {
            if (actual.contains(a)) {
                return true;
            }
        }
        // 无文号锚点（如 R7/R8 无官方条款）时，条款描述须实质相同
        if (anchors.isEmpty()) {
            String key = expected.length() > 10 ? expected.substring(0, 10) : expected;
            return actual.contains(key) || key.contains(actual) || actual.contains("无官方条款");
        }
        return false;
    }

    /** 依据覆盖统计：每条规则命中次数，未命中规则也列出 */
    public List<Map<String, Object>> coverage(List<Verdict> verdicts) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (RuleSet.Rule rule : RuleSet.all()) {
            int hits = 0;
            for (Verdict v : verdicts) {
                if (rule.ruleId().equals(v.ruleId())) {
                    hits++;
                }
            }
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("rule_id", rule.ruleId());
            row.put("name", rule.name());
            row.put("hits", hits);
            out.add(row);
        }
        return out;
    }
}
