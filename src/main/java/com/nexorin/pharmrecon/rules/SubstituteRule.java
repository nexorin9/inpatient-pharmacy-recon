package com.nexorin.pharmrecon.rules;

import com.nexorin.pharmrecon.entity.DrugCandidate;
import com.nexorin.pharmrecon.entity.DrugDictionary;
import com.nexorin.pharmrecon.model.DrugMovement;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * R4 串换药品：流水内药品编码集合与院内字典集合做差，差集非空即命中。
 * 依据 domain/rules/医保违规负面清单.md §1 第38条第4项。
 * 前提：院内药品字典可用；字典缺失时判不可判定并转人工，不硬判。
 */
public final class SubstituteRule {

    public static final String RULE_ID = "R4";
    public static final String BASIS = RuleSet.byId("R4").basisClause();

    private final DrugDictionary dictionary;

    public SubstituteRule(DrugDictionary dictionary) {
        this.dictionary = dictionary;
    }

    public boolean dictionaryAvailable() {
        return dictionary != null && dictionary.size() > 0;
    }

    /** 命中判定：返回差集编码（串换嫌疑）；字典不可用返回 null（不可判定） */
    public Set<String> hits(List<DrugMovement> movements) {
        if (!dictionaryAvailable()) {
            return null;
        }
        Set<String> dictCodes = new HashSet<>();
        for (DrugCandidate c : dictionary.all()) {
            dictCodes.add(c.drugCodeHis());
        }
        Set<String> diff = new HashSet<>();
        for (DrugMovement m : movements) {
            if (m.drugCodeHis() != null && !m.drugCodeHis().isBlank() && !dictCodes.contains(m.drugCodeHis())) {
                diff.add(m.drugCodeHis());
            }
        }
        return diff;
    }
}
