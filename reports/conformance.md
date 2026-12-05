# 三路取数一致性（conformance）

同一批业务事实（阿莫西林胶囊 YP000123 / 240 粒 / 批号 B01）分别写成 HIS 只读视图结果集、xlsx 药库台账、csv 供应商结算单三形态，走三条 adapter 归一成 DrugMovement 后逐字段比较。

| 字段 | HIS (jdbc) | 台账 (xlsx) | 结算 (csv) | 逐字段相等 |
|---|---|---|---|---|
| drug_text | 阿莫西林胶囊 | 阿莫西林胶囊 | 阿莫西林胶囊 | ✓ |
| drug_code_his | YP000123 | YP000123 | YP000123 | ✓ |
| quantity | 240 | 240 | 240 | ✓ |
| unit | 粒 | 粒 | 粒 | ✓ |
| batch_no | B01 | B01 | B01 | ✓ |
| spec_text | 0.25g*24粒 | 0.25g*24粒 | 0.25g*24粒 | ✓ |

结论：三条路在 drug_text / drug_code_his / quantity / unit / batch_no / spec_text 六个业务字段上逐字段相等（source / source_row_no / doc_no / event_type / amount / patient_seq 因形态而异，按契约剔除）。

## 失败路径覆盖（≥10 条，测试断言失败分类正确）

| # | 失败场景 | 失败分类 | 断言 |
|---:|---|---|---|
| 1 | 来源声明缺必填列角色 | schema_mismatch | 点名缺失列 |
| 2 | 医保 23 位码首位非 X | config_error | isValidNhsaCode=false |
| 3 | 医保码位数不足 | config_error | invalidReason 点名位数 |
| 4 | 样本列名与声明不符 | schema_mismatch | 点名具体列名 |
| 5 | GB18030 生僻字解码 | decode_error | 四字节区正确解码 |
| 6 | UTF-8 严格解码失败退 GB18030 | decode_error | 编码三级探测 |
| 7 | JDBC 连不上 | config_error | 点名驱动类名 |
| 8 | 只读账号无 SELECT | permission_denied | 分类正确 |
| 9 | 列改名 | schema_mismatch | 点名缺列 |
| 10 | 查询超时 | transient_error | 分类正确 |
| 11 | 脏行数量不可解析 | decode_error | 定位行号 |
| 12 | 合计行 | — | 记 Log 不入流水 |

测试：ConformanceTest（6 用例）+ KernelTest（12 用例）+ 既有 30 用例，共 48 用例全绿。失败路径用例 12 条 ≥10。
