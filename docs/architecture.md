# 架构：四层状态机 / 错误码 / 失败恢复 / 审计链

## 一、四层状态机

```
取数级   NOT_FETCHED ──▶ FETCHED ──▶ PARTIAL ──▶ FAILED
                          │           │
                          └──▶ DEGRADED (模型不可达, 转精确码对齐)

判定级   PENDING ──▶ RESOLVED_EXACT_CODE ──▶ RESOLVED_MODEL
                     RESOLVED_MODEL ──▶ REJECTED (拒判, 转人工)
                     PENDING ──▶ DEFERRED (批次差/时点差, 待确认)

差异级   DIFF_HARD / DIFF_SOFT / UNMATCHED ──人工勾选──▶ CONFIRMED ──写回──▶ WRITTEN_BACK
                       └──取消勾选──▶ 回退到 DIFF_HARD / DIFF_SOFT

写回级   PENDING_SUBMIT ──▶ SUBMITTING ──▶ ACKED
                                 ├──▶ REJECTED (4xx, 不重试)
                                 ├──▶ PARTIAL (accepted>0 且 rejected>0)
                                 └──▶ REPLAYABLE (超时/5xx, 同幂等键可重投)
```

产品只推进到 `CONFIRMED`；`WRITTEN_BACK` 才是真实业务状态改变点。

## 二、错误码表

| 错误码 | 含义 | 典型场景 | 是否重试 |
|---|---|---|---|
| config_error | 配置缺失/非法 | 来源声明缺必填项、凭据环境变量缺失、state 文件损坏 | 否 |
| transient_error | 暂时性故障 | JDBC 查询超时、模型 429/5xx、网络超时 | 是（≤2 次退避） |
| permission_denied | 无权限 | 只读账号无 SELECT、模型 401/403 | 否 |
| decode_error | 解码失败 | GB18030 三级探测失败、xlsx 脏行 | 否（定位行号转人工） |
| schema_mismatch | 列/字段不匹配 | 列改名、缺列、请求体缺字段 | 否 |
| REJECTED | 回执侧拒绝 | 写回 4xx | 否 |
| REPLAYABLE | 回执可重投 | 写回超时/5xx | 是（同幂等键） |

## 三、失败恢复矩阵

| 失败 | 恢复动作 | 状态影响 |
|---|---|---|
| 单来源取数失败 | 其余来源照常出结果；失败进 manifest 五类计数；命令退出码非零 | 不推进该来源差异级 |
| 模型不可达 | 降级精确码对齐；未对齐全量进 unmatched-manual.csv | 判定级 REJECTED，不静默通过、不写回 |
| 模型输出不合 Schema | 协议错误 + 重试 1 次；仍不合 → 拒判转人工 | 同上 |
| 写回超时/5xx | 进 REPLAYABLE，同幂等键可重投 | 差异级停在 CONFIRMED，不误标 WRITTEN_BACK |
| 写回部分成功 | PARTIAL，逐条 rejected 进 manifest | 已 ACK 项保持 WRITTEN_BACK |
| 同业务日期重跑 | 同幂等键更新既有单据；导出包逐字节相同 | 不产生第二份差异表 |

## 四、审计链结构

manifest.json 只增不改，含：run_id / business_date / generated_at / sources（水位、状态、失败分类计数）/
verdicts（规则号 + 依据 + 原文片段）/ confirmations / receipts / model_calls（调用审计元数据）。

患者标识只以 HMAC-SHA256(业务日期 + 住院号 + 盐) 截断 12 位出现；凭据与连接串口令一律不写 manifest。

## 五、边界校验

- 非法状态转换拦截：不得从 CONFIRMED 直接跳 WRITTEN_BACK（SubmitStateMachine）。
- 路径穿越：inbox 与 out 目录越界拒绝（resolveFile 只在此两目录内解析）。
- 参数校验：业务日期 yyyy-MM-dd、来源名合法、未知参数报错并给用法提示。
- 隐私不变量：导出包扫描器检出患者可识别字段即失败（PrivacyGuard）。
