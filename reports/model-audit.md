# 模型调用审计说明

manifest.json 的 model_calls 段记录每次调用：request_id / model / host / duration_ms / retries /
input_digest（sha256 摘要，不记药名全文与患者明细）/ degraded / schema_passed / error_code。只增不改。

本次样例 run 未配置 MODEL_BASE_URL / MODEL_API_KEY，模型网关判定为不可用，归并走确定性基线
（精确码对齐），model_calls 为空且 degraded=false（因样例编码全部精确对齐，未触发语义归并调用）。
真实端点接入条件：信息科配置环境变量后，语义归并调用会逐条追加到 model_calls。

## 协议兼容测试（本地协议替身，只在 src/test）

- 请求头断言：Authorization: Bearer $MODEL_API_KEY、Content-Type: application/json。
- 请求体断言：model / messages / response_format.json_schema（strict=true，四字段必填）。
- 响应解析：越候选集编码、evidence 为空、非 JSON、缺字段四种不合规一律拒判转人工（KernelTest.structuredResponseRejectsOutOfCandidates）。
- 错误语义：401/403 零重试直接降级；429/5xx 指数退避 ≤2 次；超时 30s（OpenAiCompatibleClient）。

记录里只有哈希没有原文；降级调用带 degraded=true；终端运行摘要给出调用/失败/降级三个计数（model_calls 段可查）。
