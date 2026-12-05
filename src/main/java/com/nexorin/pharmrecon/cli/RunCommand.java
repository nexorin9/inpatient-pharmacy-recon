package com.nexorin.pharmrecon.cli;

import com.nexorin.pharmrecon.adapter.SourceReadResult;
import com.nexorin.pharmrecon.adapter.csv.CsvSettlementSource;
import com.nexorin.pharmrecon.adapter.xlsx.XlsxLedgerSource;
import com.nexorin.pharmrecon.audit.ManifestWriter;
import com.nexorin.pharmrecon.audit.PrivacyGuard;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.model.SourceFingerprint;
import com.nexorin.pharmrecon.report.DifferenceNoteWriter;
import com.nexorin.pharmrecon.report.DiffRow;
import com.nexorin.pharmrecon.report.DiffTableWriter;
import com.nexorin.pharmrecon.report.ExportBundle;
import com.nexorin.pharmrecon.report.UnmatchedWriter;
import com.nexorin.pharmrecon.rules.BasisChainValidator;
import com.nexorin.pharmrecon.rules.QuantityRules;
import com.nexorin.pharmrecon.rules.RuleHit;
import com.nexorin.pharmrecon.rules.UnitConversionTable;
import com.nexorin.pharmrecon.state.StateStore;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecException;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import com.nexorin.pharmrecon.terminal.ConsoleStyle;
import com.nexorin.pharmrecon.terminal.DiffRowView;
import com.nexorin.pharmrecon.terminal.TerminalRenderer;
import com.nexorin.pharmrecon.terminal.TokenException;
import com.nexorin.pharmrecon.terminal.TokenRegistry;
import com.nexorin.pharmrecon.util.Ids;
import com.nexorin.pharmrecon.util.Texts;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * run 子命令：跑一次住院药房发药对账，落 out/&lt;业务日期&gt;/ 导出包。
 *
 * <p>主路径：来源声明 → 取数（三路适配层）→ 统一内部模型 → 口径规则判定 → 导出包。
 */
@Command(name = "run", description = "跑一次住院药房发药对账，落 out/<业务日期>/ 导出包")
public class RunCommand implements Callable<Integer> {

    private static final String LEDGER_SOURCE = "pharmacy-ledger";
    private static final String VENDOR_SOURCE = "vendor-settlement";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 终端令牌层：色值、状态标记与画面文字的唯一来源（tokens.properties） */
    private TokenRegistry tokens;
    private ConsoleStyle style;

    @Option(names = "--date", required = true, paramLabel = "<yyyy-MM-dd>", description = "业务日期")
    String businessDate;

    @Option(names = "--source", split = ",", paramLabel = "<name>", description = "参与本次运行的来源名（逗号分隔；默认全部已声明来源）")
    List<String> sourceNames = new ArrayList<>();

    @Option(names = "--home", defaultValue = ".", paramLabel = "<dir>", description = "项目根目录")
    String home;

    @Option(names = "--spec-dir", defaultValue = "sources", paramLabel = "<dir>", description = "来源声明目录")
    String specDir;

    @Option(names = "--input-dir", defaultValue = "inbox", paramLabel = "<dir>", description = "投递目录（放当日导出文件）")
    String inputDir;

    @Option(names = "--out-dir", defaultValue = "out", paramLabel = "<dir>", description = "导出包输出目录")
    String outDir;

    @Override
    public Integer call() {
        try {
            // 令牌层先起来：画面规则没有就谈不上渲染，缺令牌直接失败（不回退默认值）
            tokens = TokenRegistry.load();
            style = ConsoleStyle.create(tokens);
        } catch (TokenException e) {
            // 令牌层没起来，连状态标记都取不到：给一行最小可读的失败信息
            System.err.println("pharm-recon 启动失败 " + e.failureClass() + " " + e.getMessage());
            return 2;
        }
        try {
            return run();
        } catch (SourceSpecException e) {
            System.err.println(style.marker("fail") + " " + e.failureClass() + " " + e.getMessage());
            return 2;
        } catch (Exception e) {
            System.err.println(style.marker("fail") + " transient_error " + e.getMessage());
            return 2;
        }
    }

    private Integer run() throws Exception {
        Path homePath = Paths.get(home).toAbsolutePath().normalize();
        if (businessDate == null || businessDate.isBlank()) {
            System.err.println("[fail] config_error 业务日期不能为空（--date yyyy-MM-dd）");
            return 2;
        }
        try {
            LocalDate.parse(businessDate, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (DateTimeParseException e) {
            System.err.println("[fail] config_error 业务日期格式应为 yyyy-MM-dd：" + businessDate);
            return 2;
        }

        // 1. 来源声明
        List<SourceSpec> declared = SourceSpecLoader.loadAll(homePath.resolve(specDir));
        Set<String> declaredNames = new LinkedHashSet<>();
        for (SourceSpec spec : declared) {
            declaredNames.add(spec.name);
        }
        List<SourceSpec> specs = declared;
        if (!sourceNames.isEmpty()) {
            Set<String> wanted = new LinkedHashSet<>();
            for (String raw : sourceNames) {
                if (raw != null && !raw.isBlank()) {
                    wanted.add(raw.trim());
                }
            }
            for (String name : wanted) {
                if (!declaredNames.contains(name)) {
                    System.err.println("[fail] config_error 来源 '" + name + "' 未在 " + specDir + " 声明（已声明："
                            + String.join("、", declaredNames) + "）");
                    return 2;
                }
            }
            specs = new ArrayList<>();
            for (SourceSpec spec : declared) {
                if (wanted.contains(spec.name)) {
                    specs.add(spec);
                }
            }
        }

        // 2. 取数：一个来源失败不终止整条命令
        Map<String, SourceReadResult> results = new LinkedHashMap<>();
        List<Map<String, Object>> sourceStatus = new ArrayList<>();
        Map<String, Path> sourceFiles = new LinkedHashMap<>();
        for (SourceSpec spec : specs) {
            String type = spec.connection.type.toLowerCase(Locale.ROOT);
            Map<String, Object> status = new LinkedHashMap<>();
            status.put("name", spec.name);
            status.put("display_name", spec.displayName);
            status.put("type", type);
            if ("jdbc".equals(type)) {
                status.put("status", "warn");
                status.put("reason", "JDBC 只读视图适配层尚未接入，本次未参与");
                sourceStatus.add(status);
                System.out.println(tokens.get("label.source") + "  " + pad(spec.name, tokens.getInt("col.width.source-name"))
                        + style.marker("warn") + " JDBC 只读视图适配层尚未接入，本次未参与");
                continue;
            }
            Path file = SourceSpecLoader.resolveFile(spec, homePath.resolve(inputDir), homePath);
            SourceReadResult result = switch (type) {
                case "csv" -> new CsvSettlementSource(spec, file).read();
                case "xlsx" -> new XlsxLedgerSource(spec, file).read();
                default -> throw new SourceSpecException("config_error", "未接入的来源类型：" + type);
            };
            results.put(spec.name, result);
            sourceFiles.put(spec.name, file);
            status.put("status", "ok");
            status.put("file", relative(homePath, file));
            status.put("rows_read", result.rowsRead);
            status.put("movements", result.movements.size());
            status.put("problems", result.problems.size());
            status.put("logs", result.logs);
            sourceStatus.add(status);
            System.out.println(tokens.get("label.source") + "  " + pad(spec.name, tokens.getInt("col.width.source-name"))
                    + style.marker("ok") + " 读 " + result.rowsRead + " 行 → 取数 " + result.movements.size()
                    + " 条，" + tokens.get("label.source.dirty") + " " + result.problems.size() + " 条");
            String sourceIndent = spaces(tokens.getInt("layout.indent.detail"));
            for (SourceReadResult.RowProblem problem : result.problems) {
                System.out.println(sourceIndent + tokens.get("label.source.dirty") + "  第 " + problem.rowNo
                        + " 行：" + problem.reason);
            }
            for (String log : result.logs) {
                System.out.println(sourceIndent + tokens.get("label.source.note") + "  " + log);
            }
        }

        SourceReadResult ledgerResult = results.get(LEDGER_SOURCE);
        SourceReadResult vendorResult = results.get(VENDOR_SOURCE);
        if (ledgerResult == null || vendorResult == null) {
            System.err.println("[fail] config_error 本次对账需要 " + LEDGER_SOURCE + " 与 " + VENDOR_SOURCE
                    + " 两个来源（当前可用：" + String.join("、", results.keySet()) + "）");
            return 2;
        }

        // 3. 判定
        UnitConversionTable units = UnitConversionTable.merge(specs);
        Map<String, DrugMovement> ledgerByCode = new LinkedHashMap<>();
        List<String> unmatched = new ArrayList<>();
        for (DrugMovement m : ledgerResult.movements) {
            DrugMovement prev = ledgerByCode.putIfAbsent(m.drugCodeHis(), m);
            if (prev != null) {
                unmatched.add("台账里 " + m.drugCodeHis() + " 出现多行（第 " + prev.sourceRowNo() + " 行与第 "
                        + m.sourceRowNo() + " 行），本轮不判差异，转人工");
            }
        }
        Map<String, DrugMovement> vendorByCode = new LinkedHashMap<>();
        for (DrugMovement m : vendorResult.movements) {
            DrugMovement prev = vendorByCode.putIfAbsent(m.drugCodeHis(), m);
            if (prev != null) {
                unmatched.add("结算单里 " + m.drugCodeHis() + " 出现多行（第 " + prev.sourceRowNo() + " 行与第 "
                        + m.sourceRowNo() + " 行），本轮不判差异，转人工");
            }
        }

        List<DiffRow> diffs = new ArrayList<>();
        List<String> deferred = new ArrayList<>();
        int consistent = 0;
        Set<String> matched = new LinkedHashSet<>();
        Path vendorFile = sourceFiles.get(VENDOR_SOURCE);

        for (DrugMovement vendor : vendorResult.movements) {
            DrugMovement ledger = ledgerByCode.get(vendor.drugCodeHis());
            if (ledger == null) {
                unmatched.add("结算单有、药库台账没有：" + vendor.drugTextRaw() + "（" + vendor.drugCodeHis()
                        + "，结算单第 " + vendor.sourceRowNo() + " 行）");
                continue;
            }
            matched.add(vendor.drugCodeHis());
            RuleHit hit = QuantityRules.compare(ledger, vendor, units);
            if (hit == null) {
                if (QuantityRules.comparable(ledger, vendor, units)) {
                    consistent++;
                } else {
                    deferred.add(vendor.drugTextRaw() + "（" + vendor.drugCodeHis() + "）：包装比缺失或基准单位不同，判不了");
                }
                continue;
            }
            diffs.add(buildDiff(businessDate, ledger, vendor, hit, vendorResult, vendorFile, homePath));
        }
        for (DrugMovement ledger : ledgerResult.movements) {
            if (!matched.contains(ledger.drugCodeHis())) {
                unmatched.add("药库台账有、结算单没有：" + ledger.drugTextRaw() + "（" + ledger.drugCodeHis()
                        + "，台账第 " + ledger.sourceRowNo() + " 行）");
            }
        }

        // 4. 导出包（四件套：diff-table / unmatched-manual / manifest / 差异说明）
        Path outDateDir = homePath.resolve(outDir).resolve(businessDate);
        Path csv = DiffTableWriter.write(outDateDir, diffs);

        // 4a. 人工清单：三类来源（未对齐 / 歧义拒绝 / 待确认），need_from 与 need_material 由类型映射
        List<UnmatchedWriter.Entry> unmatchedEntries = new ArrayList<>();
        int idx = 0;
        for (String item : unmatched) {
            String did = Ids.diffId(businessDate, "unmatched", idx++, "R9");
            String[] nf = UnmatchedWriter.needFromMaterial(UnmatchedWriter.UNMATCHED, "");
            unmatchedEntries.add(new UnmatchedWriter.Entry(did, UnmatchedWriter.UNMATCHED,
                    item, "", "", "", "", "", "", nf[0], nf[1]));
        }
        for (String item : deferred) {
            String did = Ids.diffId(businessDate, "deferred", idx++, "R7");
            boolean isBatch = item.startsWith("批次");
            String[] nf = UnmatchedWriter.needFromMaterial(UnmatchedWriter.DEFERRED,
                    isBatch ? "批次差" : "时点差");
            unmatchedEntries.add(new UnmatchedWriter.Entry(did, UnmatchedWriter.DEFERRED,
                    item, "", "", "", "", "", "", nf[0], nf[1]));
        }
        Path unmatchedCsv = UnmatchedWriter.write(outDateDir, unmatchedEntries);

        // 4b. 依据链三级回指校验：断裂即中断导出，不允许「先导出再补依据」
        BasisChainValidator basisValidator = new BasisChainValidator((file, rowNo) -> {
            SourceReadResult src;
            if (file != null && file.contains("vendor")) {
                src = vendorResult;
            } else if (file != null && file.contains("ledger")) {
                src = ledgerResult;
            } else {
                return null;
            }
            return src != null ? src.rawLines.get(rowNo) : null;
        });
        for (DiffRow row : diffs) {
            int rowNo;
            try {
                rowNo = Integer.parseInt(row.sourceRowNo);
            } catch (NumberFormatException e) {
                rowNo = -1;
            }
            basisValidator.validate(new BasisChainValidator.Verdict(
                    row.basisRule, row.basisClause, row.sourceFile, rowNo, row.sourceQuote));
        }

        // 4c. 差异说明 + 打印视图 + 封面（附加件）
        DifferenceNoteWriter.write(outDateDir, businessDate, diffs, unmatchedEntries);

        // 4d. 隐私不变量扫描：检出患者可识别字段即失败
        PrivacyGuard privacy = new PrivacyGuard(System.getenv("PHARM_RECON_SALT"));
        List<String> exported = new ArrayList<>();
        try {
            for (String fn : new String[]{ExportBundle.DIFF_TABLE, ExportBundle.UNMATCHED_MANUAL, ExportBundle.NOTE}) {
                exported.add(new String(Files.readAllBytes(outDateDir.resolve(fn)), StandardCharsets.UTF_8));
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("导出包回读失败：" + e.getMessage(), e);
        }
        privacy.requireClean(exported.stream().map(s -> s.replace("\uFEFF", "")).toList());

        String sourceFingerprint = SourceFingerprint.ofAll(specs);
        String runId = Ids.runId(businessDate, sourceFingerprint);
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("version", "1.0");
        manifest.put("run_id", runId);
        manifest.put("business_date", businessDate);
        manifest.put("generated_at", LocalDateTime.now().format(STAMP));
        manifest.put("source_fingerprint", sourceFingerprint);
        manifest.put("idempotency_key", Ids.idempotencyKey(businessDate, sourceFingerprint));
        manifest.put("sources", sourceStatus);
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("hard_diff", diffs.size());
        counts.put("deferred", deferred.size());
        counts.put("consistent", consistent);
        counts.put("unmatched", unmatchedEntries.size());
        manifest.put("counts", counts);
        List<Map<String, Object>> verdicts = new ArrayList<>();
        for (DiffRow row : diffs) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("diff_id", row.diffId);
            v.put("rule", row.basisRule);
            v.put("basis_clause", row.basisClause);
            v.put("source_file", row.sourceFile);
            v.put("source_row_no", row.sourceRowNo);
            v.put("source_quote", row.sourceQuote);
            v.put("basis_trace_id", "T-" + row.diffId);
            verdicts.add(v);
        }
        manifest.put("verdicts", verdicts);
        manifest.put("unmatched", unmatched);
        manifest.put("deferred", deferred);
        manifest.put("model_calls", new ArrayList<>());
        manifest.put("degraded", false);
        Path manifestPath = ManifestWriter.write(outDateDir, manifest);

        // 4e. state 水位与幂等键：按业务日期 + 来源指纹记账，同日重跑不前移
        try {
            StateStore stateStore = new StateStore(homePath.resolve("state"));
            for (SourceReadResult ignored : results.values()) {
                stateStore.save(LEDGER_SOURCE, businessDate, sourceFingerprint, runId);
                break;
            }
        } catch (java.io.IOException e) {
            System.err.println("[warn] state 水位写入失败：" + e.getMessage());
        }

        // 5. 终端渲染：四态（空/错/加载/满数据），画面规则全部取自令牌层
        TerminalRenderer renderer = new TerminalRenderer(tokens, style);
        System.out.println();
        boolean hasFail = false;
        for (Map<String, Object> s : sourceStatus) {
            if ("fail".equals(s.get("status"))) {
                hasFail = true;
            }
        }
        if (hasFail) {
            // 错态：来源不可用 + 失败分类 + 明写「未静默跳过」
            System.out.println(style.paint("color.fail", tokens.get("copy.error.title")));
            System.out.println("  " + tokens.get("copy.error.hint"));
            for (Map<String, Object> s : sourceStatus) {
                if ("fail".equals(s.get("status")) || "warn".equals(s.get("status"))) {
                    System.out.println("  " + s.get("name") + " " + s.getOrDefault("reason", ""));
                }
            }
        }
        if (diffs.isEmpty() && unmatchedEntries.isEmpty()) {
            // 空态：明写未取到条数与来源
            System.out.println(style.paint("color.ok", tokens.get("copy.empty.title")));
            System.out.println("  " + tokens.get("copy.empty.hint"));
        } else {
            // 满数据态：差异摘要 + 定宽明细表，窄终端自动切竖排明细
            List<DiffRowView> views = DiffRowView.ofAll(diffs);
            System.out.print(renderer.render(views, deferred.size(), unmatchedEntries.size(),
                    tokens.detectTerminalWidth()));
            for (String item : deferred) {
                System.out.println(style.paint("color.warn", tokens.get("label.deferred")) + " " + item);
            }
        }
        System.out.println(tokens.get("label.export") + " "
                + style.accent(relative(homePath, outDateDir) + "/"));
        System.out.println("  " + DiffTableWriter.FILE_NAME + "  " + diffs.size() + " 条差异");
        System.out.println("  " + UnmatchedWriter.FILE_NAME + "  " + unmatchedEntries.size() + " 条人工清单");
        System.out.println("  " + ManifestWriter.FILE_NAME + "  run_id=" + manifest.get("run_id"));
        return hasFail ? 3 : 0;
    }

    private DiffRow buildDiff(String businessDate, DrugMovement ledger, DrugMovement vendor, RuleHit hit,
                              SourceReadResult vendorResult, Path vendorFile, Path homePath) {
        DiffRow row = new DiffRow();
        row.diffId = Ids.diffId(businessDate, vendor.source(), vendor.sourceRowNo(), hit.ruleId());
        row.diffType = QuantityRules.diffType(hit.ruleId());
        row.drugText = vendor.drugTextRaw();
        row.drugCode = vendor.drugCodeHis();
        row.quantityHis = "";
        row.quantityLedger = plain(ledger.quantity()) + " " + nz(ledger.unitText());
        row.quantityVendor = plain(vendor.quantity()) + " " + nz(vendor.unitText());
        row.unit = vendor.unitText();
        row.batchNo = vendor.batchNo();
        row.basisRule = hit.ruleId();
        row.basisClause = hit.basisClause();
        row.sourceFile = relative(homePath, vendorFile);
        row.sourceRowNo = String.valueOf(vendor.sourceRowNo());
        row.sourceQuote = Texts.truncate(vendorResult.rawLines.get(vendor.sourceRowNo()),
                tokens.getInt("format.source.quote.max"));
        row.verdict = "硬差异";
        return row;
    }

    private static String fingerprint(List<SourceSpec> specs, Map<String, SourceReadResult> results) {
        StringBuilder sb = new StringBuilder();
        for (SourceSpec spec : specs) {
            sb.append(spec.name).append('=').append(spec.incrementalKey).append(';');
        }
        for (Map.Entry<String, SourceReadResult> entry : results.entrySet()) {
            sb.append(entry.getKey()).append('#').append(entry.getValue().movements.size()).append(';');
        }
        return Ids.sha256(sb.toString());
    }

    private static String relative(Path home, Path file) {
        try {
            return home.relativize(file).toString();
        } catch (IllegalArgumentException e) {
            return file.toString();
        }
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    private static String pad(String value, int width) {
        StringBuilder sb = new StringBuilder(value);
        while (sb.length() < width) {
            sb.append(' ');
        }
        return sb.toString();
    }

    /** 缩进：空格数取自令牌层 */
    private static String spaces(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
