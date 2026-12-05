package com.nexorin.pharmrecon.rules;

/**
 * 一条规则命中记录：规则号 → 依据（文件 + 文号 + 条款）→ 原始值 → 归一值 → 差异方向。
 * 依据链必须能三级回指：规则号 → 依据条款 → 来源文件 + 行号 + 原文片段。
 */
public record RuleHit(
        String ruleId,
        String basisClause,
        String rawValue,
        String normalizedValue,
        String direction) {
}
