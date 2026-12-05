# 输出样例（完整）

本文件存放 README「输出样例」小节的完整回显，供需要逐字段核对的读者查阅。README 正文只保留精简片段与指路链接。所有内容采集自真实运行，业务标识与金额均已脱敏。

## 差异表 out/<业务日期>/diff-table.csv

UTF-8 with BOM，Excel 双击直开。每一行回答三个问题：差在哪、依据是什么、去哪看。

```csv
diff_id,diff_type,drug_text,drug_code,quantity_ledger,quantity_vendor,unit,batch_no,basis_rule,basis_clause,source_file,source_row_no,source_quote,verdict
Dc57937c7bc,单位换算差,阿莫西林胶囊,YP000123,240 粒,10 盒,盒,SAMPLE-BATCH-A01,R3,domain/rules/医保违规负面清单.md §3.3「……改变计价单位多收费」,tests/samples/vendor-settlement.csv,2,"SAMPLE-PS20261118-001,示例供应商A,YP000123,阿莫西林胶囊,0.25g*24粒,盒,SAMPLE-BATCH-A01,10,12.50,125.00,2026-11-18,SAMPLE-CK20261118-0031",硬差异
Dfb4115cc3f,数量差,头孢曲松钠注射液,YP000456,8 支,10 支,支,SAMPLE-BATCH-B02,R1,domain/corpus/prescribing/rx_mgmt_measure（卫生部令第53号《处方管理办法》）第三十七条「四查十对」,tests/samples/vendor-settlement.csv,3,"SAMPLE-PS20261118-001,示例供应商A,YP000456,头孢曲松钠注射液,1g*10支,支,SAMPLE-BATCH-B02,10,18.80,188.00,2026-11-18,SAMPLE-CK20261118-0031",硬差异
```

## 终端输出（满数据态）

```text
来源  pharmacy-ledger     [ok]  读 9 行 → 取数 7 条，脏行 1 条
        脏行  第 10 行：库存数量不可解析：「待核」
        说明  合计行已跳过（Excel 第 11 行）
来源  vendor-settlement   [ok]  读 10 行 → 取数 7 条，脏行 2 条
        脏行  第 9 行：缺列行（表头 12 列，本行只有 7 列）
        脏行  第 10 行：数量不可解析：「待补」

差异  5 条（数量差 2 / 单位换算差 3）· 判不了 0 条 · 未对齐 2 条

[1] 单位换算差  阿莫西林胶囊 盒  YP000123
    台账 240 粒  |  结算 10 盒  |  批号 SAMPLE-BATCH-A01
    依据 R3 · domain/rules/医保违规负面清单.md §3.3「……改变计价单位多收费」
    来源 tests/samples/vendor-settlement.csv:2
```

## 审计清单 out/<业务日期>/manifest.json

只增不改的审计链：运行号、业务日期、逐来源水位与失败分类计数、每条判定的规则号与依据、来源行号与原文片段。

```json
{
  "version": "1.0",
  "run_id": "Rcfd2378a1c57",
  "business_date": "2026-11-18",
  "counts": { "hard_diff": 5, "deferred": 0, "consistent": 1, "unmatched": 2 }
}
```

## 空态与错态

空态（投递目录无当日文件且无回退样例）、错态（业务日期格式错误、来源未声明、表头缺关键列）的真实回显见 `docs/screenshots/02-empty-state.txt` 与 `docs/screenshots/03-error-state.txt`。
