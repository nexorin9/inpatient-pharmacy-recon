package com.nexorin.pharmrecon.gateway;

import com.nexorin.pharmrecon.util.Ids;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 调用审计：每次调用记 request_id / model / 主机名 / 耗时 / 重试 / 输入摘要哈希（不记原文） */
public final class ModelCallAudit {

    /** 一条调用元数据 */
    public record ModelCallRecord(String requestId, String model, String host, long durationMs,
                                  int retries, String inputDigest, boolean degraded,
                                  boolean schemaPassed, String errorCode) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("request_id", requestId);
            m.put("model", model);
            m.put("host", host);
            m.put("duration_ms", durationMs);
            m.put("retries", retries);
            m.put("input_digest", inputDigest);
            m.put("degraded", degraded);
            m.put("schema_passed", schemaPassed);
            m.put("error_code", errorCode);
            return m;
        }
    }

    private final List<ModelCallRecord> records = new ArrayList<>();

    public void record(ModelGateway.MergeRequest request, ModelConfig config, long durationMs,
                       int retries, boolean schemaPassed, String errorCode) {
        String digest = Ids.sha256(request == null ? "" : request.sourceDrugText() + "|" + request.sourceQuantity());
        records.add(new ModelCallRecord(
                "MR" + Ids.sha256(digest + records.size()).substring(0, 10),
                config.model, hostOf(config.baseUrl), durationMs, retries,
                digest, errorCode != null, schemaPassed, errorCode));
    }

    public List<ModelCallRecord> records() {
        return List.copyOf(records);
    }

    public int degradedCount() {
        int n = 0;
        for (ModelCallRecord r : records) {
            if (r.degraded()) {
                n++;
            }
        }
        return n;
    }

    public int failedCount() {
        int n = 0;
        for (ModelCallRecord r : records) {
            if (r.errorCode() != null) {
                n++;
            }
        }
        return n;
    }

    public List<Map<String, Object>> toMaps() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ModelCallRecord r : records) {
            out.add(r.toMap());
        }
        return out;
    }

    static String hostOf(String baseUrl) {
        if (baseUrl == null) {
            return "";
        }
        try {
            return java.net.URI.create(baseUrl).getHost();
        } catch (Exception e) {
            return baseUrl;
        }
    }
}
