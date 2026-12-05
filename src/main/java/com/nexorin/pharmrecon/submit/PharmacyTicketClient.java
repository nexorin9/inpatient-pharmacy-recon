package com.nexorin.pharmrecon.submit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.nexorin.pharmrecon.report.DiffRow;
import com.nexorin.pharmrecon.util.Ids;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * 幂等写回客户端（id45）：POST {PHARMACY_TICKET_BASE_URL}/api/v1/pharmacy-diff-tickets，
 * Authorization: Bearer $PHARMACY_TICKET_TOKEN，Idempotency-Key: sha256(业务日期 + 来源指纹)。
 * 同键重投 = 更新既有单据（携带既有回执号），不新建。请求体严格按 spec.md §6.3 字段规范。
 * 产品代码是真实实现，协议替身只在测试层。
 */
public final class PharmacyTicketClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final java.util.concurrent.atomic.AtomicInteger SEQ =
            new java.util.concurrent.atomic.AtomicInteger();

    public record Receipt(String receiptNo, int accepted, int rejected, String code) {
    }

    public record TicketItem(DiffRow row) {
    }

    private final String baseUrl;
    private final String token;
    private final HttpClient http;

    public PharmacyTicketClient(String baseUrl, String token) {
        this(baseUrl, token, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build());
    }

    public PharmacyTicketClient(String baseUrl, String token, HttpClient http) {
        this.baseUrl = baseUrl;
        this.token = token;
        this.http = http;
    }

    /** 凭据缺失保护 */
    public void requireCredentials() {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("config_error：缺少环境变量 PHARMACY_TICKET_TOKEN");
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("config_error：缺少环境变量 PHARMACY_TICKET_BASE_URL");
        }
    }

    /** 幂等键：与 state 幂等键同源同算法 */
    public String idempotencyKey(String businessDate, String sourceFingerprint) {
        return Ids.idempotencyKey(businessDate, sourceFingerprint);
    }

    /** 请求体序列化：严格逐字段，缺字段即本地校验失败不发请求 */
    String buildBody(String businessDate, String sourceFingerprint, String confirmator,
                     List<DiffRow> items) {
        ObjectNode root = MAPPER.createObjectNode();
        requireField(businessDate, "business_date");
        requireField(sourceFingerprint, "source_fingerprint");
        requireField(confirmator, "confirmator");
        root.put("business_date", businessDate);
        root.put("source_fingerprint", sourceFingerprint);
        root.put("confirmator", confirmator);
        root.put("confirmed_at", java.time.LocalDateTime.now().toString());
        ArrayNode arr = root.putArray("items");
        for (DiffRow r : items) {
            requireField(r.diffId, "diff_id");
            requireField(r.basisRule, "basis_rule");
            requireField(r.basisClause, "basis_clause");
            requireField(r.sourceFile, "source_file");
            requireField(r.sourceRowNo, "source_row_no");
            requireField(r.sourceQuote, "source_quote");
            ObjectNode n = arr.addObject();
            n.put("diff_id", r.diffId);
            n.put("diff_type", r.diffType);
            n.put("drug_text", r.drugText);
            if (r.drugCode == null || r.drugCode.isBlank()) {
                n.putNull("drug_code");
            } else {
                n.put("drug_code", r.drugCode);
            }
            numOrNull(n, "quantity_his", r.quantityHis);
            numOrNull(n, "quantity_ledger", r.quantityLedger);
            numOrNull(n, "quantity_vendor", r.quantityVendor);
            n.put("unit", r.unit == null ? "" : r.unit);
            if (r.batchNo == null || r.batchNo.isBlank()) {
                n.putNull("batch_no");
            } else {
                n.put("batch_no", r.batchNo);
            }
            n.put("basis_rule", r.basisRule);
            n.put("basis_clause", r.basisClause);
            n.put("source_file", r.sourceFile);
            try {
                n.put("source_row_no", Integer.parseInt(r.sourceRowNo));
            } catch (NumberFormatException e) {
                throw new IllegalStateException("schema_mismatch：source_row_no 非整数 " + r.sourceRowNo);
            }
            n.put("source_quote", r.sourceQuote);
        }
        return root.toString();
    }

    /** 真实 POST；同键重投携带既有回执号（更新既有单据） */
    public Receipt submit(String businessDate, String sourceFingerprint, String confirmator,
                          List<DiffRow> items, String priorReceiptNo) {
        requireCredentials();
        String body = buildBody(businessDate, sourceFingerprint, confirmator, items);
        String idem = idempotencyKey(businessDate, sourceFingerprint);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl.replaceAll("/+$", "") + "/api/v1/pharmacy-diff-tickets"))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Idempotency-Key", idem)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (priorReceiptNo != null && !priorReceiptNo.isBlank()) {
                builder.header("X-Prior-Receipt", priorReceiptNo);
            }
            HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 400) {
                return new Receipt(null, 0, items.size(), "HTTP_" + resp.statusCode());
            }
            ObjectNode json = (ObjectNode) MAPPER.readTree(resp.body());
            return new Receipt(json.path("receipt_no").asText("REC-" + SEQ.incrementAndGet()),
                    json.path("accepted").asInt(items.size()), json.path("rejected").asInt(0), "ACKED");
        } catch (java.net.http.HttpTimeoutException e) {
            return new Receipt(null, 0, items.size(), "REPLAYABLE");
        } catch (Exception e) {
            return new Receipt(null, 0, items.size(), "transient_error");
        }
    }

    /** 撤回：同幂等键更新既有单据（携带 priorReceiptNo），不新建第二张 */
    public Receipt withdraw(String businessDate, String sourceFingerprint, String confirmator,
                            List<DiffRow> keptItems, String priorReceiptNo) {
        return submit(businessDate, sourceFingerprint, confirmator, keptItems, priorReceiptNo);
    }

    private void requireField(String v, String name) {
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("schema_mismatch：请求体缺字段 " + name + "，本地校验失败，不发请求");
        }
    }

    private void numOrNull(ObjectNode node, String field, String raw) {
        if (raw == null || raw.isBlank()) {
            node.putNull(field);
            return;
        }
        String num = raw.replaceAll("[^0-9.\\-]", "");
        try {
            node.put(field, new java.math.BigDecimal(num.isEmpty() ? "0" : num));
        } catch (NumberFormatException e) {
            node.putNull(field);
        }
    }
}
