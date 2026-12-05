package com.nexorin.pharmrecon.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * OpenAI-compatible 唯一实现：POST {base_url}/chat/completions，
 * Authorization: Bearer $MODEL_API_KEY，model=$MODEL_NAME。
 * 请求体附 JSON Schema 约束输出为 {matched_code|null, confidence, evidence, reject_reason}。
 * 业务层只调 ModelGateway；本类是唯一出站实现，协议替身只在 src/test。
 */
public final class OpenAiCompatibleClient implements ModelGateway {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final AtomicInteger REQ_SEQ = new AtomicInteger();

    private final ModelConfig config;
    private final HttpClient http;
    private final ModelCallAudit audit;

    public OpenAiCompatibleClient(ModelConfig config) {
        this(config, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(config.timeoutSeconds)).build(),
                new ModelCallAudit());
    }

    public OpenAiCompatibleClient(ModelConfig config, HttpClient http, ModelCallAudit audit) {
        this.config = config;
        this.http = http;
        this.audit = audit;
    }

    public ModelCallAudit audit() {
        return audit;
    }

    @Override
    public boolean available() {
        return config.configured();
    }

    @Override
    public CallResult call(MergeRequest request) {
        if (!available()) {
            return new CallResult(new MergeResponse(null, 0.0, "", "模型端点未配置"), true, "config_error", 0);
        }
        int retries = 0;
        String lastError = null;
        while (retries <= config.maxRetries) {
            long start = System.nanoTime();
            try {
                String body = buildBody(request, config.model);
                HttpRequest httpRequest = HttpRequest.newBuilder()
                        .uri(URI.create(config.baseUrl.replaceAll("/+$", "") + "/chat/completions"))
                        .header("Authorization", "Bearer " + config.apiKey)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(config.timeoutSeconds))
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> resp = http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
                long ms = (System.nanoTime() - start) / 1_000_000;
                if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                    audit.record(request, config, ms, retries, false, "permission_denied");
                    return new CallResult(new MergeResponse(null, 0.0, "", "鉴权失败 " + resp.statusCode()),
                            true, "permission_denied", retries);
                }
                if (resp.statusCode() == 429 || resp.statusCode() >= 500) {
                    lastError = "HTTP " + resp.statusCode();
                    audit.record(request, config, ms, retries, false, "transient_error");
                    retries++;
                    backoff(retries);
                    continue;
                }
                if (resp.statusCode() >= 400) {
                    audit.record(request, config, ms, retries, false, "config_error");
                    return new CallResult(new MergeResponse(null, 0.0, "", "客户端错误 " + resp.statusCode()),
                            true, "config_error", retries);
                }
                MergeResponse parsed = parseResponse(resp.body(), request);
                audit.record(request, config, ms, retries, true, null);
                return new CallResult(parsed, false, null, retries);
            } catch (java.net.http.HttpTimeoutException e) {
                lastError = "timeout";
                retries++;
                if (retries <= config.maxRetries) {
                    backoff(retries);
                }
            } catch (Exception e) {
                audit.record(request, config, 0, retries, false, "transient_error");
                return new CallResult(new MergeResponse(null, 0.0, "", "调用失败：" + e.getMessage()),
                        true, "transient_error", retries);
            }
        }
        audit.record(request, config, 0, retries, false, "transient_error");
        return new CallResult(new MergeResponse(null, 0.0, "", "重试耗尽：" + lastError),
                true, "transient_error", retries);
    }

    /** 解析响应并按候选集约束校验：越候选集编码一律拒绝 */
    public static MergeResponse parseResponse(String json, MergeRequest request) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            String text = content.isTextual() ? content.asText() : content.toString();
            JsonNode obj = text.trim().startsWith("{") ? MAPPER.readTree(text) : MAPPER.readTree(json);
            String matched = obj.path("matched_code").isNull() ? null : obj.path("matched_code").asText(null);
            double confidence = obj.path("confidence").isNumber() ? obj.path("confidence").asDouble() : 0.0;
            String evidence = obj.path("evidence").asText("");
            String reject = obj.path("reject_reason").asText("");
            if (obj.isMissingNode() || obj.path("matched_code").isMissingNode()) {
                return new MergeResponse(null, confidence, evidence, "响应缺 matched_code 字段（协议错误）");
            }
            if (matched != null && !isInCandidates(matched, request)) {
                return new MergeResponse(null, confidence, evidence,
                        "模型返回不在候选集内的编码 " + matched + "，拒绝采纳");
            }
            if (evidence == null || evidence.isBlank()) {
                return new MergeResponse(null, confidence, evidence, "evidence 为空（依据缺失，不得判通过）");
            }
            return new MergeResponse(matched, confidence, evidence, reject);
        } catch (Exception e) {
            return new MergeResponse(null, 0.0, "", "响应解析失败：" + e.getMessage());
        }
    }

    private static boolean isInCandidates(String code, MergeRequest request) {
        for (MergeRequest.Candidate c : request.candidates()) {
            if (code.equals(c.code())) {
                return true;
            }
        }
        return false;
    }

    /** 请求体：messages + response_format json_schema（结构化输出约束） */
    public static String buildBody(MergeRequest request, String model) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("model", model);
        ArrayNode messages = root.putArray("messages");
        ObjectNode sys = messages.addObject();
        sys.put("role", "system");
        sys.put("content", "你是院内药品归并助手，只能在给定候选集内选择编码。" +
                "只输出 JSON：{matched_code（候选集内编码或null）, confidence(0-1), evidence(一句话依据), reject_reason}。");
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        ObjectNode payload = user.putObject("content");
        payload.put("source_drug_text", request.sourceDrugText());
        payload.put("source_unit", request.sourceUnit());
        payload.put("source_quantity", request.sourceQuantity());
        ArrayNode cands = payload.putArray("candidates");
        for (MergeRequest.Candidate c : request.candidates()) {
            ObjectNode n = cands.addObject();
            n.put("code", c.code());
            n.put("generic_name", c.genericName());
            n.put("alias_names", c.aliasNames());
            n.put("dosage_form", c.dosageForm());
            n.put("spec_text", c.specText());
            n.put("package_ratio", c.packageRatio());
        }
        ObjectNode format = root.putObject("response_format");
        format.put("type", "json_schema");
        ObjectNode schema = format.putObject("json_schema");
        schema.put("name", "drug_merge_result");
        schema.put("strict", true);
        ObjectNode schemaNode = schema.putObject("schema");
        ObjectNode props = schemaNode.putObject("properties");
        props.putObject("matched_code").put("type", "string");
        props.putObject("confidence").put("type", "number");
        props.putObject("evidence").put("type", "string");
        props.putObject("reject_reason").put("type", "string");
        schemaNode.putArray("required").add("matched_code").add("confidence")
                .add("evidence").add("reject_reason");
        return root.toString();
    }

    private void backoff(int attempt) {
        try {
            Thread.sleep(Math.min(2000L * (1L << Math.max(0, attempt - 1)), 8000L));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    String nextRequestId() {
        return "MR" + System.currentTimeMillis() + "-" + REQ_SEQ.incrementAndGet();
    }
}
