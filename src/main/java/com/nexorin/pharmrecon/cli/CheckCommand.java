package com.nexorin.pharmrecon.cli;

import com.nexorin.pharmrecon.adapter.Source;
import com.nexorin.pharmrecon.adapter.SourceRegistry;
import com.nexorin.pharmrecon.adapter.csv.CsvSettlementSource;
import com.nexorin.pharmrecon.adapter.jdbc.JdbcDrugMovementSource;
import com.nexorin.pharmrecon.adapter.xlsx.XlsxLedgerSource;
import com.nexorin.pharmrecon.source.CredentialResolver;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import com.nexorin.pharmrecon.stream.Message;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * check 子命令（id31）：逐来源连通体检，输出 [ok]/[warn]/[fail] + 失败分类与原因摘要。
 * 一个来源挂掉不终止整条命令；全 ok=0，有 warn=0，有 fail=非零。
 */
@Command(name = "check", description = "开工前逐来源连通体检")
public class CheckCommand implements Callable<Integer> {

    @Option(names = "--home", defaultValue = ".", description = "项目根目录")
    String home;

    @Option(names = "--spec-dir", defaultValue = "sources", description = "来源声明目录")
    String specDir;

    @Option(names = "--input-dir", defaultValue = "inbox", description = "投递目录")
    String inputDir;

    @Override
    public Integer call() {
        Path homePath = Paths.get(home).toAbsolutePath().normalize();
        List<SourceSpec> specs = SourceSpecLoader.loadAll(homePath.resolve(specDir));
        int fails = 0, warns = 0;
        System.out.println("连通体检 " + specs.size() + " 个来源：");
        for (SourceSpec spec : specs) {
            Source.CheckResult result = checkOne(spec, homePath);
            String marker = switch (result.status()) {
                case ok -> "[ok]";
                case warn -> "[warn]";
                case fail -> "[fail]";
            };
            System.out.println("  " + marker + " " + spec.name + " [" + spec.connection.type + "] "
                    + result.reason()
                    + (result.failureClass() == null ? "" : "（" + result.failureClass() + "）"));
            if (result.status() == Message.SourceStatus.fail) {
                fails++;
            } else if (result.status() == Message.SourceStatus.warn) {
                warns++;
            }
        }
        if (fails > 0) {
            System.out.println("体检结论：" + fails + " 个来源 fail，" + warns + " 个 warn");
            return 1;
        }
        System.out.println("体检结论：全部可用" + (warns > 0 ? "（" + warns + " 个 warn）" : ""));
        return 0;
    }

    private Source.CheckResult checkOne(SourceSpec spec, Path home) {
        String type = spec.connection.type.toLowerCase(Locale.ROOT);
        switch (type) {
            case "jdbc":
                // 配置完整性 → 凭据可得性 → 连接可达，逐层降级为 warn/fail
                try {
                    Map<String, String> creds = CredentialResolver.resolve(spec);
                    JdbcDrugMovementSource jdbc = new JdbcDrugMovementSource(spec,
                            creds.get("url"), creds.get("user"), creds.get("password"),
                            creds.get("driver_class_name"));
                    return jdbc.check();
                } catch (CredentialResolver.CredentialException e) {
                    return new Source.CheckResult(Message.SourceStatus.warn, Message.FailureClass.config_error,
                            "凭据未配置：" + e.variableName() + "（run 取数将跳过该来源）");
                }
            case "csv":
            case "xlsx":
                Path file = null;
                try {
                    file = SourceSpecLoader.resolveFile(spec, home.resolve(inputDir), home);
                } catch (Exception e) {
                    return new Source.CheckResult(Message.SourceStatus.fail, Message.FailureClass.config_error,
                            "来源文件不存在");
                }
                if (!Files.isReadable(file)) {
                    return new Source.CheckResult(Message.SourceStatus.fail, Message.FailureClass.permission_denied,
                            "来源文件不可读");
                }
                return new Source.CheckResult(Message.SourceStatus.ok, null,
                        "样本可读（" + home.relativize(file) + "）");
            default:
                return new Source.CheckResult(Message.SourceStatus.fail, Message.FailureClass.config_error,
                        "未知连接方式 " + type);
        }
    }
}
