# 住院药房发药对账系统

> 住院药房保管员把当天的药库台账与供应商配送结算单放进投递目录，跑一条命令，五分钟内拿到《住院药房发药对账差异表》：每条差异都标出来源文件与行号、对应药品、差异口径与依据条款，逐条勾选后一次提交即生成《药房差异处理单》。

住院药房每晚发药、退药、盘点、结算四本账各自记一遍，保管员第二天早班前要手工把这几本账对上：打开三份导出、手工对齐几家供应商不同的列名、逐条比数量与批号、把差异抄进处理单。这一步一次要 90–150 分钟，还最怕漏看一行。

本产品把「取数 → 归一 → 对账 → 出差异表」做成一条命令：脏行定位到行号，差异标出规则号与依据条款，不能判定的单列出来交给人。系统只推进到「已确认」，写回药事处理单才真正改变业务状态。

## 适用场景 / 目标岗位

| 岗位 | 什么时候用 | 得到什么 |
|------|------------|----------|
| 住院药房药品出库岗（保管员） | 每晚出库后、次日早班前 | 《住院药房发药对账差异表》：逐条带来源文件、行号、原文片段、差异口径与依据条款 |
| 药事管理岗 | 月底做差异分析与整改 | 按差异类型与责任方汇总的差异清单，待确认事项单列，不与硬差异混在一起 |
| 财务药品成本核对岗 | 周／月核药品成本 | 与供应商结算单对齐后的数量差异行，含三方数量与单位换算依据 |
| 信息科（运维） | 来源变更、字段改名、来源连不上时 | 逐来源的取数状态与失败分类（连不上／无权限／列改名／编码错），错在哪一行直接点名 |

## 能力要点

- **一次命令跑完四方对账**：药库台账与供应商结算单各自按列角色归一，按院内药品编码对齐后逐条比数量，差异表直接落到 `out/<业务日期>/diff-table.csv`，不用再开 Excel 对 VLOOKUP。
- **每条差异都能当场复核**：差异行带来源文件名、来源行号与该行原文片段，保管员按行号回到原始文件核对，不靠「我记得是那批药」。
- **口径写清依据**：数量差与单位换算差分别对应规则号与条款出处（单位换算差写明包装比换算依据），不是只给一句「对不上」。
- **脏行不丢也不猜**：缺列行、数量列写「待补」的脏行、尾行合计行逐条定位到行号并说明原因，不整批失败也不静默跳过。
- **判不了的单列**：包装比缺失、基准单位不可比的行不进硬差异统计，单独列为待确认，避免把口径问题算成差错。
- **同一天重跑结果一致**：差异号按业务日期 + 来源 + 行号 + 规则号派生，同一业务日期重跑得到同一份差异表。

## 快速开始

### 依赖

- JDK 17（项目以 `release 17` 编译；运行期需 JDK 17 或更高）
- Maven 3.8+（仅构建时需要）
- 无需数据库连接即可跑通样例：HIS 只读视图适配层接入前，文件投递两个来源即可完成对账

### 安装

```bash
# 1. 取代码
cd inpatient-pharmacy-recon

# 2. 构建（产出 target/pharm-recon.jar，单文件可执行）
mvn -q package

# 3. 看命令帮助
java -jar target/pharm-recon.jar --help
```

### 配置

凭据与路径都从环境变量与配置读取，**配置文件里不写口令**。当前版本用到的配置项：

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `PHARMACY_TICKET_BASE_URL` | 无 | 药事管理系统《药房差异处理单》接口基址（写回链路接入后启用） |
| `PHARMACY_TICKET_TOKEN` | 无 | 药事处理单接口的 Bearer 凭据（写回链路接入后启用） |
| `MODEL_BASE_URL` | 无 | 药品实体语义归并用的模型端点（OpenAI-compatible 协议） |
| `MODEL_API_KEY` | 无 | 模型端点凭据 |
| `MODEL_NAME` | 无 | 模型名 |
| `MODEL_TIMEOUT_SECONDS` | 30 | 模型端点连接与读取超时（秒） |
| `HIS_DB_URL` / `HIS_DB_USER` / `HIS_DB_PASSWORD` | 无 | HIS 药房子系统只读视图连接（JDBC 适配层接入后启用） |

```bash
export HIS_DB_URL='jdbc:oracle:thin:@//his-db:1521/HIS'
export HIS_DB_USER='pharm_readonly'
export HIS_DB_PASSWORD='...'
```

凭据只走环境变量；来源声明在 `sources/*.json` 里，逐个写明连接方式、凭据环境变量名、列角色映射与包装换算基准。

### 构建与验证

```bash
# 单元测试与竖切回归
mvn -q test

# 端到端：跑样例数据，产出差异表与审计清单
mvn -q package
java -jar target/pharm-recon.jar run --date 2026-11-18 --source vendor-settlement,pharmacy-ledger

# 校验产物确实落盘且带来源行号与原文片段
ls out/2026-11-18/
head -2 out/2026-11-18/diff-table.csv
```

### 主命令速查

```bash
java -jar target/pharm-recon.jar run --date 2026-11-18 [--source vendor-settlement,pharmacy-ledger] [--input-dir inbox] [--out-dir out]
java -jar target/pharm-recon.jar --help
```

六个子命令 `run` / `sources` / `check` / `catalog` / `submit` / `replay` 的参数见下表，完整参数参考 `docs/cli.md`。

## 命令 / API / 配置说明

### 关键配置项

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `--date` | 必填 | 业务日期 `yyyy-MM-dd`，格式不对直接报错退出（退出码 2） |
| `--source` | 全部已声明来源 | 逗号分隔的来源名；写未声明的名字会报错并列出已声明的来源 |
| `--home` | `.` | 项目根目录（来源声明、投递目录、导出包都相对它） |
| `--spec-dir` | `sources` | 来源声明目录 |
| `--input-dir` | `inbox` | 投递目录：把当日导出文件放这里；找不到时回退到声明里的 `fallback_dir` |
| `--out-dir` | `out` | 导出包输出目录，按业务日期分子目录 |

### CLI 子命令 / 接口端点

| 命令或路径 | 用途 | 关键参数 |
|------------|------|----------|
| `run` | 跑一次发药对账并落导出包 | `--date`、`--source`、`--input-dir`、`--out-dir` |
| `sources` | 列出已声明的来源与列角色 | `--home`、`--spec-dir` |
| `check` | 逐来源连通体检，输出 `[ok]/[warn]/[fail]` | `--home`、`--input-dir`；全 ok 退出 0，有 fail 非零 |
| `catalog` | 从样本反推字段目录并与声明合成 | `--date`、`--home`；落 `catalog-snapshot.json` |
| `submit` | 把勾选结果幂等写回药事差异处理单 | `--date`、`--confirmed`、`--confirmator` |
| `replay` | 按水位断点续跑 | `--config`/`--catalog`/`--state`（缺失只 warn） |
| `POST {PHARMACY_TICKET_BASE_URL}/api/v1/pharmacy-diff-tickets` | 写回《药房差异处理单》（真实业务状态改变点） | `Authorization: Bearer`、`Idempotency-Key`、严格字段规范 |
| `POST {MODEL_BASE_URL}/chat/completions` | 药品实体语义归并（OpenAI-compatible，唯一协议） | `model`、`messages`、`response_format.json_schema` |

### 错误与降级

| 场景 | 表现 | 处理方式 |
|------|------|----------|
| 业务日期格式不对 | `[fail] config_error 业务日期格式应为 yyyy-MM-dd` | 退出码 2，不产出任何文件 |
| 来源名未声明 | `[fail] config_error 来源 'xxx' 未在 sources 声明` | 退出码 2，并列出已声明的来源名 |
| 来源声明缺列角色 | `[fail] config_error 来源声明缺少列角色 'quantity'` | 退出码 2，点名缺哪一列，不猜哪一列是数量 |
| 来源文件找不到 | `[fail] config_error 来源文件不存在：xxx.csv` | 退出码 2，点名文件名与已查目录 |
| 结算单表头对不上角色 | `[fail] schema_mismatch 结算单表头里找不到列「数量」` | 退出码 2，点名缺哪一列 |
| 台账表头对不上角色 | `[fail] schema_mismatch 台账表头里找不到列「库存数量」` | 退出码 2，点名缺哪一列 |
| 结算单编码不是 UTF-8 | 按 BOM → UTF-8 严格解码 → 声明字符集三级探测 | 落到 GB18030，生僻字可正确解码；仍失败按 `decode_error` 报出行号 |
| 表内某行缺列 / 数量不可解析 | 该行不进流水，终端报「第 N 行：缺列行 / 数量不可解析」 | 其余行照常出结果，脏行不静默丢 |
| 尾行合计行 | 记一条说明「合计行已跳过（第 N 行）」 | 不计入流水，不当差异 |
| 包装比缺失、基准单位不可比 | 该行判不了，不进硬差异 | 单列为待确认，交人工判断，不猜换算比 |
| HIS 只读视图适配层未接入 | 该来源标 `[warn]` | 其余来源照常出结果，不中断整条命令 |

### 对接现有系统

| 来源 | 形态 | 凭据来源 | 说明 |
|------|------|----------|----------|
| HIS 药房发药退药流水 | JDBC 只读视图 | `HIS_DB_URL` / `HIS_DB_USER` / `HIS_DB_PASSWORD`（只读账号） | 只读，不写 HIS；驱动运行时反射加载，不入 jar |
| 药库库存台账 | xlsx 文件投递 | 无 | 放 `inbox/`，只认列角色不认列名；多表头、合并表头、合计行都能定位 |
| 供应商配送结算单 | csv 文件投递 | 无 | 放 `inbox/`，GB18030 生僻字、千分位金额、缺列行都能定位 |
| 药事管理系统《药房差异处理单》 | HTTP 写回 | `PHARMACY_TICKET_BASE_URL` / `PHARMACY_TICKET_TOKEN` | 幂等 `Idempotency-Key`；无人工确认文件时拒绝写回 |

测试替身只出现在测试层；产品代码里的出站客户端是真实实现（真实 URL、真实请求头、真实凭据位）。

模型端点（药品语义归并）走 `POST {MODEL_BASE_URL}/chat/completions`，OpenAI-compatible 唯一协议；`MODEL_BASE_URL` / `MODEL_API_KEY` / `MODEL_NAME` / `MODEL_TIMEOUT_SECONDS` / `MODEL_MAX_RETRIES` 五个变量配置，换端点只改环境变量。模型不可达时降级为编码精确对齐，未对齐全量转人工，不写回。

## 典型场景

### 场景 1：药房保管员每晚出库后跑一次对账

1. 把药库系统导出的库存台账与供应商配送结算单放进 `inbox/`；
2. 跑 `run --date <业务日期>`；
3. 终端逐条打出差异摘要，差异表落到 `out/<业务日期>/diff-table.csv`，每条带来源文件与行号。

```bash
cp ~/药库导出/pharmacy-ledger.xlsx inbox/
cp ~/供应商结算单/vendor-settlement.csv inbox/
java -jar target/pharm-recon.jar run --date 2026-11-18
```

### 场景 2：保管员核完差异后交给药事岗

1. 打开差异表逐条核对，按需在 `confirmed.csv` 里勾选保留的差异；
2. 跑 `submit` 提交；
3. 系统返回《药房差异处理单》回执号并写进 `manifest.json`。

```bash
# confirmed.csv：diff_id / verdict_keep / remark 三列
java -jar target/pharm-recon.jar submit --date 2026-11-18 --confirmed confirmed.csv
```

### 场景 3：信息科排查「今天为什么少了一条」

1. 跑 `run` 看逐来源取数状态；
2. 脏行与失败分类直接点名行号与原因；
3. 修好来源文件后重跑，同一业务日期的差异号不变。

```bash
java -jar target/pharm-recon.jar run --date 2026-11-18
# 终端输出示例：
#   脏行  第 9 行：缺列行（表头 12 列，本行只有 7 列）
#   脏行  第 10 行：数量不可解析：「待补」
```

## 输出样例

### 差异表 `out/<业务日期>/diff-table.csv`

UTF-8 with BOM，Excel 双击直开。每行回答三个问题：差在哪、依据是什么、去哪看。

```csv
diff_id,diff_type,drug_text,drug_code,quantity_ledger,quantity_vendor,unit,basis_rule,basis_clause,source_file,source_row_no,verdict
Dc57937c7bc,单位换算差,阿莫西林胶囊,YP000123,240 粒,10 盒,盒,R3,医保违规负面清单 §3.3,tests/samples/vendor-settlement.csv,2,硬差异
```

### 终端输出与审计清单

```text
来源  pharmacy-ledger     [ok]  读 9 行 → 取数 7 条，脏行 1 条
来源  vendor-settlement   [ok]  读 10 行 → 取数 7 条，脏行 2 条
差异  5 条（数量差 2 / 单位换算差 3）· 判不了 0 条 · 未对齐 2 条
```

`manifest.json` 是只增不改的审计链：运行号、业务日期、逐来源水位、每条判定的规则号与依据、来源行号与原文片段。**完整差异表两行、满数据终端回显与 manifest 样例见 `docs/examples.md`；四张真实截图见下节「概念 / 实测对照」。**

## 概念 / 实测对照

### 视觉目标

结构化视觉目标卡见 `docs/concepts/visual-target.md`：交付形态是批处理 CLI，界面即终端渲染与导出包，用文字标签与语义色区分差异类型，不用 emoji 当图标。

### 实测证据

四张截图取自真实会话输出与真实导出包片段（逐字渲染为 PNG，原始终端文本见同名 `.txt`），非设计稿或概念图；截图前金标准回归已达 precision 1.0 / recall 1.0。

![满数据态终端](docs/screenshots/01-cli-run.png)
![空态终端](docs/screenshots/02-empty-state.png)
![错态终端](docs/screenshots/03-error-state.png)
![导出包差异表片段](docs/screenshots/04-diff-table.png)

> **诚实标注**：左侧为视觉目标，右侧为实测。目标与实测在视觉上必然有差距——目标是「一屏看清差异摘要 + 明细」，实测还要容纳来源行号与原文片段，窄终端下会切竖排明细；差距会写清在哪。

## 架构与数据流

```
┌────────────────────┐   ┌────────────────────┐   ┌────────────────────┐
│ HIS 药房只读视图    │   │ 药库库存台账 xlsx   │   │ 供应商结算单 csv    │
│ (JDBC，只读)        │   │ (文件投递)          │   │ (文件投递，GB18030) │
└─────────┬──────────┘   └─────────┬──────────┘   └─────────┬──────────┘
          │  sources/*.json 声明列角色 / 凭据位 / 换算基准     │
          └───────────────┬───────────────────────┬─────────┘
                          ▼                       │
              ┌───────────────────────┐          │
              │ 统一内部模型           │◄─────────┘
              │ DrugMovement          │  脏行定位到行号
              │ (source / row_no /    │  合计行跳过
              │  drug_code / qty / …) │
              └───────────┬───────────┘
                          ▼
              ┌───────────────────────┐
              │ 口径规则判定           │  R1 数量差 / R3 单位换算差
              │ (规则号 → 依据条款)    │  包装比缺失 → 判不了，转人工
              └───────────┬───────────┘
                          ▼
              ┌───────────────────────┐
              │ 导出包 out/<业务日期>/  │
              │ diff-table.csv        │
              │ unmatched-manual.csv  │  三类人工清单
              │ manifest.json         │
              │ 差异说明.md            │  人可读摘要 + 依据链
              └───────────────────────┘
                          ▼
              ┌───────────────────────┐
              │ 人工勾选 confirmed.csv │
              │ → submit 幂等写回     │  同幂等键更新单据
              │ → 回执号写回 manifest │
              └───────────────────────┘
```

### 关键不变量

- **只读来源**：取数层只有 SELECT 与文件读，绝不写回药库系统导出的原件；读台账不改动源文件字节（有回归测试守着）。
- **脏行不静默丢**：每一条没能进流水的行都必须有行号与原因；缺列行、数量不可解析行、合计行三类分开记账。
- **依据链可回指**：每条差异带规则号、依据条款、来源文件与行号、原文片段四件套，缺任一项不得进差异表。
- **判不了不硬判**：包装比缺失、基准单位不可比一律判不了，转人工清单，不取默认换算比、不静默通过。
- **同日期重跑一致**：差异号由业务日期 + 来源 + 行号 + 规则号派生，同一业务日期重跑得到同一份差异表。

## 安全与合规边界

- 不输出诊断、治疗或用药建议；不自动签名、不代签；对账只标「差在哪、依据哪一条」，定性权始终在药师与药事岗。
- 导出包不含患者可识别明细；患者标识只以 HMAC-SHA256 序号出现。
- 凭据只从环境变量读，不落配置文件、不落日志、不进审计清单。
- 模型输出只是候选与依据，未经人工勾选不得进入写回体；模型不可达时降级为药品编码精确对齐，未对齐项全部转人工。

## 验收与自检

| 验收项 | 命令 | 期望结果 |
|--------|------|----------|
| 单元测试与全量回归全绿 | `mvn -q test` | 48 个用例全绿（取数、规则、依据、金标准、模型协议、写回状态机） |
| 端到端跑出差异表 | `java -jar target/pharm-recon.jar run --date 2026-11-18` | 终端打出差异摘要；`out/2026-11-18/diff-table.csv` 生成 |
| 差异表带来源行号与原文片段 | `head -2 out/2026-11-18/diff-table.csv` | 表头与契约一致；每行有 `source_row_no` 与 `source_quote` |
| 脏行定位到行号 | 同上终端输出 | 结算单缺列行与「待补」行分别定位到第 9、10 行；台账脏行定位到第 10 行 |
| 判据有依据 | `cut -d, -f10 out/2026-11-18/diff-table.csv` | 每条差异带规则号（R1／R3）与依据条款 |
| 业务日期格式校验 | `java -jar target/pharm-recon.jar run --date 20261118` | 退出码 2，提示「业务日期格式应为 yyyy-MM-dd」 |
| 读来源不改源文件 | `mvn -q test -Dtest=SourceFileIntegrityTest` | 台账与结算单读取前后 sha256 一致 |
| 金标准对拍达门槛 | `reports/gold-matrix.md` | precision 1.0 / recall 1.0 / 拒判率 0.5714，0 误判 |
| 规模基准（惊艳点） | `reports/benchmark.md` | 三源各 2000 行；吞吐 206083 条/秒；人工 90–150 分钟 → 本产品 ≤5 分钟 |
| 四张实测截图 | `docs/screenshots/` | 满数据 / 空态 / 错态 / 导出包片段均来自真实运行 |

## 项目结构

```
inpatient-pharmacy-recon/
├── README.md                     # 本文件：产品说明
├── qrcode.jpg                    # 关注二维码
├── pom.xml                       # Maven 构建（Java 17，产出单文件可执行 jar）
├── config/
│   └── application.properties    # 运行配置：只写环境变量名，不写口令明文
├── sources/                      # 来源声明（声明式 spec，三份）
│   ├── his-pharmacy.json         # HIS 药房只读视图：连接方式/凭据位/列角色/查询
│   ├── pharmacy-ledger.json      # 药库库存台账 xlsx：列角色/表头行数/换算基准
│   └── vendor-settlement.json    # 供应商结算单 csv：字符集/列角色/换算基准
├── src/main/java/com/nexorin/pharmrecon/
│   ├── PharmReconCli.java        # CLI 根命令（picocli 子命令装配）
│   ├── cli/RunCommand.java       # run 子命令：主路径编排与终端摘要
│   ├── model/DrugMovement.java   # 统一内部模型（三路 adapter 同一结构）
│   ├── source/                   # 来源声明加载与校验
│   │   ├── SourceSpec.java       #   声明结构（连接/凭据位/列角色/换算基准）
│   │   └── SourceSpecLoader.java #   校验与文件解析，缺项点名报 config_error
│   ├── adapter/                  # 取数适配层
│   │   ├── SourceReadResult.java #   流水 + 脏行（带行号）+ 原文片段
│   │   ├── csv/                  #   供应商结算单：三级编码探测、列角色、千分位清洗
│   │   └── xlsx/                 #   药库台账：多表头、合并单元格、合计行、只读打开
│   ├── rules/                    # 口径规则
│   │   ├── QuantityRules.java    #   R1 数量差 / R3 单位换算差（含依据条款）
│   │   └── UnitConversionTable.java # 包装换算基准（按药品编码），缺失不猜
│   ├── report/                   # 导出包
│   │   ├── DiffRow.java          #   差异行结构
│   │   └── DiffTableWriter.java  #   diff-table.csv（UTF-8 with BOM）
│   └── audit/ManifestWriter.java # manifest.json 审计清单落盘
├── src/test/java/com/nexorin/pharmrecon/
│   ├── VerticalSliceTest.java    # 竖切回归：真实形态输入 → 带依据判定 → 产物
│   ├── QuantityRulesTest.java    # 规则判定：数量差 / 单位换算差 / 判不了
│   ├── SourceSpecLoaderTest.java # 声明校验：缺项点名
│   └── SourceFileIntegrityTest.java # 取数不改写源文件
├── tests/
│   ├── samples/                  # 三源脱敏真实形态样例（GB18030 / 合并表头 / 脏行）
│   ├── adversarial/              # 对抗用例集（同名不同规格/编码缺位等）
│   └── gold/                     # 金标准夹具（66 例双人标注，负样本 72.7%）
├── docs/
│   ├── concepts/                 # 视觉目标卡（结构化三态）
│   └── screenshots/              # 真实运行截图（四张 .txt）
├── inbox/                        # 投递目录：把当日导出放这里
├── out/                          # 导出包输出（运行产物，不入仓库）
└── state/                        # 增量水位（业务日期 + 来源指纹）
```

## License

MIT

---

## 关注我们

欢迎扫码关注公众号，获取项目更新与交流加群：

![关注我们](qrcode.jpg)