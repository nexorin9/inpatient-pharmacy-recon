package com.nexorin.pharmrecon.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 院内药品字典加载器。字典是药品实体归并的唯一权威数据源，候选条目只能来自这里。
 * 默认加载 classpath:drug-dictionary.json；测试可注入自定义流。
 */
public final class DrugDictionary {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Doc {
        public String version;
        public String source;
        public List<Entry> drugs = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Entry {
        public String drugCodeHis;
        public String drugCodeNhsa;
        public String genericName;
        public String aliasNames;
        public String dosageForm;
        public String specText;
        public BigDecimal packageRatio;
        public String baseUnit;

        public DrugCandidate toCandidate() {
            return new DrugCandidate(drugCodeHis, drugCodeNhsa, genericName, aliasNames,
                    dosageForm, specText, packageRatio, baseUnit);
        }
    }

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);

    private final List<DrugCandidate> candidates;

    public DrugDictionary(List<DrugCandidate> candidates) {
        this.candidates = List.copyOf(candidates);
    }

    public static DrugDictionary loadDefault() {
        try (InputStream in = DrugDictionary.class.getClassLoader().getResourceAsStream("drug-dictionary.json")) {
            if (in == null) {
                throw new IllegalStateException("找不到 classpath:drug-dictionary.json");
            }
            return fromStream(in);
        } catch (IOException e) {
            throw new IllegalStateException("读取药品字典失败：" + e.getMessage(), e);
        }
    }

    public static DrugDictionary fromStream(InputStream in) throws IOException {
        Doc doc = MAPPER.readValue(in, Doc.class);
        List<DrugCandidate> list = new ArrayList<>();
        for (Entry e : doc.drugs) {
            list.add(e.toCandidate());
        }
        return new DrugDictionary(list);
    }

    public List<DrugCandidate> all() {
        return candidates;
    }

    public int size() {
        return candidates.size();
    }
}
