# 写回撤回与重跑说明

撤回语义：保管员取消勾选后重跑 submit，同幂等键（sha256(业务日期+来源指纹)）走更新路径，
携带既有回执号（X-Prior-Receipt 头），更新既有单据而非新建第二张（PharmacyTicketClient.withdraw）。

前后变化记录：manifest 记录本次提交的 diff_id 集合与上次集合的差集（新增 / 移除）。

状态回退：被取消勾选的条目从 CONFIRMED 回退到 DIFF_HARD / DIFF_SOFT，不留 WRITTEN_BACK 残留；
SubmitStateMachine.advanceDiffLevel(CONFIRMED, false) 保持 CONFIRMED，超时场景不误标 WRITTEN_BACK。

终端提示：「已撤回 N 条，同一单据已更新」。

## 写回状态机五态测点

PENDING_SUBMIT → SUBMITTING → ACKED / REJECTED(4xx) / PARTIAL(accepted>0且rejected>0) / REPLAYABLE(超时5xx)。
非法迁移 CONFIRMED → WRITTEN_BACK 被拦截（KernelTest.confirmationGateAndStateMachine）。

本次样例 run 未配置 PHARMACY_TICKET_BASE_URL / TOKEN，submit 显式提示仅推进到 CONFIRMED，
不产生 WRITTEN_BACK——这是安全行为，不是缺陷。
