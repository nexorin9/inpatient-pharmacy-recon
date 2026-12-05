# CLI 参数参考

本文件是六个子命令的完整参数速查。产品说明与快速开始见 `README.md`。所有命令形态为 `java -jar target/pharm-recon.jar <子命令> [参数]`。

## run

跑一次住院药房发药对账，落 `out/<业务日期>/` 导出包。

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `--date <yyyy-MM-dd>` | 必填 | 业务日期，格式不对退出码 2 |
| `--source <name>` | 全部已声明来源 | 逗号分隔的来源名；未声明的名字报错并列出可用来源 |
| `--home <dir>` | `.` | 项目根目录 |
| `--spec-dir <dir>` | `sources` | 来源声明目录 |
| `--input-dir <dir>` | `inbox` | 投递目录；找不到时回退声明里的 `fallback_dir` |
| `--out-dir <dir>` | `out` | 导出包输出目录，按业务日期分子目录 |

导出包六件套：`diff-table.csv`、`unmatched-manual.csv`、`差异说明.md`、`打印视图.md`、`封面.md`、`manifest.json`。退出码：0 成功、2 配置错误、3 有判定失败。

## sources

列出已声明的来源与列角色。参数：`--home`（默认 `.`）、`--spec-dir`（默认 `sources`）。

## check

开工前逐来源连通体检，输出 `[ok]` / `[warn]` / `[fail]`，一个来源失败不终止整条命令。参数：`--home`、`--spec-dir`、`--input-dir`（默认值同 `run`）。全 ok 退出 0，有 fail 非零。

## catalog

从样本反推字段目录并与来源声明合成，落 `catalog-snapshot.json`。

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `--date` | 必填 | 业务日期 |
| `--home` | `.` | 项目根目录 |
| `--spec-dir` | `sources` | 来源声明目录 |
| `--input-dir` | `inbox` | 投递目录 |
| `--out-dir` | `out` | 导出目录 |

## submit

按人工勾选结果把差异幂等写回药事处理单。只有在写回环境变量都已配置时真正出站；否则只推进到 `CONFIRMED` 并提示，不伪造 `WRITTEN_BACK`。

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `--date` | 必填 | 业务日期 |
| `--confirmed` | `confirmed.csv` | 人工确认清单，列：`diff_id / verdict_keep / remark` |
| `--home` | `.` | 项目根目录 |
| `--out-dir` | `out` | 导出目录 |
| `--confirmator` | `SYSTEM` | 确认人工号 |

## replay

按水位断点续跑，`--config` / `--catalog` / `--state` 三文件缺失只 warn 不中断。

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `--date` | 必填 | 业务日期 |
| `--config` | 无 | 配置文件 |
| `--catalog` | 无 | 字段目录文件 |
| `--state` | 无 | 水位文件 |
| `--home` | `.` | 项目根目录 |
| `--state-dir` | `state` | 水位目录 |

## 退出码

| 码 | 含义 |
|----|------|
| 0 | 成功 |
| 2 | 配置错误（日期格式、来源未声明、缺列角色、文件不存在） |
| 3 | 运行中存在判定或来源失败 |
