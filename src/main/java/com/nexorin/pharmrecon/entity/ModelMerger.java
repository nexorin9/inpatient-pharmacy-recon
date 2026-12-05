package com.nexorin.pharmrecon.entity;

import com.nexorin.pharmrecon.gateway.ModelGateway;
import com.nexorin.pharmrecon.model.DrugMovement;

import java.util.ArrayList;
import java.util.List;

/**
 * 归并内核 v2（ai_role=core 落点）：模型只在召回候选集内做语义归并，
 * 不自由生成药名。三条硬约束：
 * ① 候选集内无高置信匹配 → 拒判（REJECTED → 转人工）；
 * ② 多候选置信接近 → 歧义拒绝，绝不静默选一个；
 * ③ 解析失败/越候选集编码 → 按协议错误处理，不取第一条候选。
 * 降级：模型不可达 → 退回精确码对齐，未对齐全量转人工。
 */
public final class ModelMerger {

    /** 判定级状态机 */
    public enum Verdict {
        PENDING, RESOLVED_EXACT_CODE, RESOLVED_MODEL, REJECTED, DEFERRED, UNMATCHED
    }

    /** 归并结果 */
    public record Result(Verdict verdict, DrugCandidate candidate, String via,
                         String confidence, String evidence, String reason) {
    }

    /** 置信阈值与歧义带宽 */
    private static final double MIN_CONFIDENCE = 0.75;
    private static final double AMBIGUITY_BAND = 0.10;

    private final ModelGateway gateway;
    private final ExactCodeMatcher exactMatcher;
    private final DictionaryRecall recall;
    private final CandidateRanker ranker;

    public ModelMerger(ModelGateway gateway, DrugDictionary dictionary) {
        this.gateway = gateway;
        this.exactMatcher = new ExactCodeMatcher(dictionary);
        this.recall = new DictionaryRecall(dictionary);
        this.ranker = new CandidateRanker();
    }

    public void setGateway(ModelGateway gateway) {
        // 允许降级时替换成不可用网关
    }

    /** 归并一条流水：精确码 → 候选集 → 模型 → 拒判/降级 */
    public Result merge(DrugMovement m) {
        // 1. 确定性基线优先
        ExactCodeMatcher.Match exact = exactMatcher.match(m.drugCodeHis(), m.drugCodeNhsa());
        if (exact != null) {
            return new Result(Verdict.RESOLVED_EXACT_CODE, exact.candidate(), exact.via(),
                    "1.0", "院内编码精确对齐", null);
        }
        // 2. 模型不可达 → 降级精确码（已试过），未对齐转人工
        if (gateway == null || !gateway.available()) {
            return new Result(Verdict.UNMATCHED, null, "降级-精确码", "0.0", "",
                    "模型不可用，未做语义归并；未对齐全量转人工");
        }
        // 3. 召回候选集
        List<DrugCandidate> candidates = recall.recall(m.drugTextRaw());
        if (candidates.isEmpty()) {
            return new Result(Verdict.UNMATCHED, null, "字典召回", "0.0", "",
                    "字典中不存在该药名，召回为空集，转人工");
        }
        // 4. 组装请求
        var ranked = ranker.rank(m.drugTextRaw(), m.specText(), "", candidates);
        List<ModelGateway.MergeRequest.Candidate> reqCands = new ArrayList<>();
        // 歧义检测：同名不同规格的候选集合
        double top = ranked.isEmpty() ? 0.0 : ranked.get(0).total();
        int nearTop = 0;
        for (var s : ranked) {
            reqCands.add(new ModelGateway.MergeRequest.Candidate(
                    s.candidate().drugCodeHis(), s.candidate().genericName(), s.candidate().aliasNames(),
                    s.candidate().dosageForm(), s.candidate().specText(),
                    s.candidate().packageRatio() == null ? null : s.candidate().packageRatio().toPlainString()));
            if (Math.abs(s.total() - top) <= AMBIGUITY_BAND && s.candidate().genericName().equals(ranked.get(0).candidate().genericName())) {
                nearTop++;
            }
        }
        ModelGateway.MergeRequest request = new ModelGateway.MergeRequest(
                m.drugTextRaw(), m.unitText(),
                m.quantity() == null ? "" : m.quantity().toPlainString(), reqCands);
        ModelGateway.CallResult call = gateway.call(request);
        if (call.degraded()) {
            return new Result(Verdict.UNMATCHED, null, "降级", "0.0", "",
                    "模型不可达（" + call.errorCode() + "），未对齐全量转人工");
        }
        ModelGateway.MergeResponse resp = call.response();
        // 5. 拒判分支
        if (!resp.accepted()) {
            return new Result(Verdict.REJECTED, null, "模型", fmt(resp.confidence()), resp.evidence(),
                    resp.rejectReason() == null || resp.rejectReason().isBlank()
                            ? "候选集内无高置信匹配，拒判转人工" : resp.rejectReason());
        }
        if (resp.confidence() == null || resp.confidence() < MIN_CONFIDENCE) {
            return new Result(Verdict.REJECTED, null, "模型", fmt(resp.confidence()), resp.evidence(),
                    "最高置信低于阈值 " + MIN_CONFIDENCE + "，拒判转人工");
        }
        // 6. 越候选集编码一律拒绝（网关已校验，这里再兜底）
        DrugCandidate chosen = null;
        for (DrugCandidate c : candidates) {
            if (resp.matchedCode().equals(c.drugCodeHis())) {
                chosen = c;
                break;
            }
        }
        if (chosen == null) {
            return new Result(Verdict.REJECTED, null, "模型", fmt(resp.confidence()), resp.evidence(),
                    "模型返回不在候选集内的编码 " + resp.matchedCode() + "，拒绝采纳");
        }
        // 7. 歧义拒绝：同名多候选置信接近，不静默选一个
        if (nearTop > 1) {
            return new Result(Verdict.REJECTED, null, "模型", fmt(resp.confidence()), resp.evidence(),
                    "多候选置信接近（" + nearTop + " 个同名规格），歧义拒绝归并转人工");
        }
        return new Result(Verdict.RESOLVED_MODEL, chosen, "模型语义归并", fmt(resp.confidence()),
                resp.evidence(), null);
    }

    private static String fmt(Double v) {
        return v == null ? "0.0" : String.format("%.3f", v);
    }
}
