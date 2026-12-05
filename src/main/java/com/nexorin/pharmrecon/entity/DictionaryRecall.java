package com.nexorin.pharmrecon.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 召回层：按药名分词与规格/剂型尾缀剥离，从院内药品字典召回候选集。
 * 字典中不存在的药名召回为空集——模型不得自由生成药名。
 */
public final class DictionaryRecall {

    private final DrugDictionary dictionary;

    public DictionaryRecall(DrugDictionary dictionary) {
        this.dictionary = dictionary;
    }

    /** 召回：按药名主干与字典通用名/别名匹配，返回候选集（可能为空） */
    public List<DrugCandidate> recall(String rawName) {
        String stem = Normalizer.stripTail(rawName);
        if (stem.isEmpty()) {
            return List.of();
        }
        List<DrugCandidate> hits = new ArrayList<>();
        for (DrugCandidate c : dictionary.all()) {
            if (match(stem, c)) {
                hits.add(c);
            }
        }
        return hits;
    }

    private boolean match(String stem, DrugCandidate c) {
        String generic = Normalizer.stripTail(c.genericName());
        if (stem.equals(generic) || generic.contains(stem) || stem.contains(generic)) {
            return true;
        }
        if (c.aliasNames() != null) {
            for (String alias : c.aliasNames().split("[;；,，]")) {
                String a = Normalizer.stripTail(alias);
                if (!a.isEmpty() && (stem.equals(a) || a.contains(stem) || stem.contains(a))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 召回耗时（纳秒）进日志：由调用方记录，这里只做纯计算 */
    public long recallWithTiming(String rawName, List<DrugCandidate> sink) {
        long start = System.nanoTime();
        sink.addAll(recall(rawName));
        return System.nanoTime() - start;
    }
}
