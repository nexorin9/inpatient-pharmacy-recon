package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.cli.CatalogCommand;
import com.nexorin.pharmrecon.cli.CheckCommand;
import com.nexorin.pharmrecon.cli.ReplayCommand;
import com.nexorin.pharmrecon.cli.RunCommand;
import com.nexorin.pharmrecon.cli.SourcesCommand;
import com.nexorin.pharmrecon.cli.SubmitCommand;
import picocli.CommandLine;
import picocli.CommandLine.Command;

/**
 * 住院药房发药对账系统 · 批处理 CLI 根命令。
 *
 * <p>交付形态是命令行 + 导出包：每晚由院内任务计划调 {@code run --date <业务日期>}，
 * 次日早班前调 {@code submit --date <业务日期> --confirmed confirmed.csv}。
 */
@Command(
        name = "pharm-recon",
        mixinStandardHelpOptions = true,
        version = "pharm-recon 0.1.0",
        description = "住院药房发药对账系统 · 批处理 CLI（发药/退药/库存/供应商结算四方对账）",
        subcommands = {SourcesCommand.class, CheckCommand.class, CatalogCommand.class,
                RunCommand.class, SubmitCommand.class, ReplayCommand.class})
public class PharmReconCli implements Runnable {

    @Override
    public void run() {
        CommandLine.usage(this, System.out);
    }

    public static void main(String[] args) {
        int exitCode = new CommandLine(new PharmReconCli()).execute(args);
        System.exit(exitCode);
    }
}
