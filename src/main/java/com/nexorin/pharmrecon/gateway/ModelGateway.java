package com.nexorin.pharmrecon.gateway;

import java.util.List;

/**
 * 唯一模型出口：业务层只依赖本接口，不直接引任何厂商 SDK。
 * 只支持 OpenAI-compatible 一种协议。换端点只改环境变量。
 */
public interface ModelGateway {

    /** 归并请求：候选条目 + 待归并源药名/单位/数量 */
    record MergeRequest(
            String sourceDrugText,
            String sourceUnit,
            String sourceQuantity,
            List<Candidate> candidates) {

        public record Candidate(String code, String genericName, String aliasNames,
                                String dosageForm, String specText, String packageRatio) {
        }
    }

    /** 结构化输出：matched_code|null, confidence, evidence, reject_reason */
    record MergeResponse(
            String matchedCode,
            Double confidence,
            String evidence,
            String rejectReason) {

        public boolean accepted() {
            return matchedCode != null && !matchedCode.isBlank();
        }
    }

    /** 调用结果：响应 + 审计元数据 */
    record CallResult(MergeResponse response, boolean degraded, String errorCode, int retries) {
    }

    /** 是否可达（配置齐全且端点可达） */
    boolean available();

    /** 调用模型做语义归并 */
    CallResult call(MergeRequest request);
}
