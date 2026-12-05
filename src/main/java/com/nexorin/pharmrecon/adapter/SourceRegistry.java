package com.nexorin.pharmrecon.adapter;

import com.nexorin.pharmrecon.source.SourceSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 来源注册表：按 sources/*.json 注册来源，支持按名字选择参与本次运行的来源集合。
 */
public final class SourceRegistry {

    private final Map<String, SourceSpec> specs = new LinkedHashMap<>();

    public SourceRegistry(List<SourceSpec> all) {
        for (SourceSpec s : all) {
            specs.put(s.name, s);
        }
    }

    public Set<String> names() {
        return specs.keySet();
    }

    public SourceSpec get(String name) {
        return specs.get(name);
    }

    /** 按名字筛选；空集合表示全部。未知名字报错并点名 */
    public List<SourceSpec> select(List<String> wanted) {
        if (wanted == null || wanted.isEmpty()) {
            return new ArrayList<>(specs.values());
        }
        for (String name : wanted) {
            if (!specs.containsKey(name)) {
                throw new IllegalArgumentException("来源 '" + name + "' 未声明（已声明：" + String.join("、", specs.keySet()) + "）");
            }
        }
        List<SourceSpec> out = new ArrayList<>();
        for (SourceSpec s : specs.values()) {
            if (wanted.contains(s.name)) {
                out.add(s);
            }
        }
        return out;
    }

    public int size() {
        return specs.size();
    }
}
