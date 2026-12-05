package com.nexorin.pharmrecon.entity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 排序层：按名称相似度、规格匹配度、剂型一致度、包装比接近度排序，产出候选集顺序。
 * 同名不同规格必须召回为两个候选且排序靠前；包装比接近的候选排在前面。
 */
public final class CandidateRanker {

    /** 打分条目：候选 + 四维分数 + 总分 */
    public record Scored(DrugCandidate candidate, double name, double spec, double form, double ratio, double total) {
    }

    /** 对召回候选按源药名与源规格排序 */
    public List<Scored> rank(String rawName, String rawSpec, String rawDosage, List<DrugCandidate> candidates) {
        String stem = Normalizer.stripTail(rawName);
        String srcDosage = rawDosage != null && !rawDosage.isBlank() ? rawDosage : Normalizer.dosageForm(rawName);
        String srcSpec = Normalizer.specText(rawSpec != null ? rawSpec : rawName);
        List<Scored> out = new ArrayList<>();
        for (DrugCandidate c : candidates) {
            double name = similarity(stem, Normalizer.stripTail(c.genericName()));
            double spec = srcSpec.isEmpty() || c.specText() == null ? 0.5
                    : (Normalizer.specText(c.specText()).equals(srcSpec) ? 1.0 : 0.0);
            double form = srcDosage.isEmpty() || c.dosageForm() == null ? 0.5
                    : (c.dosageForm().equals(srcDosage) ? 1.0 : 0.0);
            double ratio = ratioCloseness(srcSpec, c.specText());
            double total = 0.4 * name + 0.25 * spec + 0.2 * form + 0.15 * ratio;
            out.add(new Scored(c, name, spec, form, ratio, total));
        }
        out.sort(Comparator.comparingDouble(Scored::total).reversed()
                .thenComparing(s -> s.candidate().drugCodeHis()));
        return out;
    }

    /** 包装比接近度：从规格串里抽包装数与字典包装比接近则高 */
    private double ratioCloseness(String srcSpec, String dictSpec) {
        Integer a = packCount(srcSpec);
        Integer b = packCount(dictSpec == null ? "" : dictSpec);
        if (a == null || b == null) {
            return 0.5;
        }
        double diff = Math.abs(a - b);
        return 1.0 / (1.0 + diff);
    }

    private Integer packCount(String spec) {
        if (spec == null) {
            return null;
        }
        var m = java.util.regex.Pattern.compile("[×xX*]\\s*([0-9]+)").matcher(spec);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    /** 编辑相似度（归一化 Levenshtein） */
    static double similarity(String a, String b) {
        if (a.equals(b)) {
            return 1.0;
        }
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                cur[j] = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1),
                        prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        int max = Math.max(a.length(), b.length());
        return 1.0 - (double) prev[b.length()] / max;
    }
}
