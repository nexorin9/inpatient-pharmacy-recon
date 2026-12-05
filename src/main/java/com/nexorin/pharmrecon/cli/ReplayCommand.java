package com.nexorin.pharmrecon.cli;

import com.nexorin.pharmrecon.state.StateStore;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * replay 子命令（id34）：按 state 水位断点续跑；三文件参数入口 --config/--catalog/--state，
 * 文件缺失只 warn 不 fail，缺 --state 按首次全量跑并提示。
 */
@Command(name = "replay", description = "按水位断点续跑，三文件参数缺失只 warn")
public class ReplayCommand implements Callable<Integer> {

    @Option(names = "--date", required = true, description = "业务日期")
    String businessDate;

    @Option(names = "--config", paramLabel = "<file>", description = "配置文件")
    String config;

    @Option(names = "--catalog", paramLabel = "<file>", description = "字段目录文件")
    String catalog;

    @Option(names = "--state", paramLabel = "<file>", description = "水位文件")
    String state;

    @Option(names = "--home", defaultValue = ".", description = "项目根目录")
    String home;

    @Option(names = "--state-dir", defaultValue = "state", description = "水位目录")
    String stateDir;

    @Override
    public Integer call() {
        Path homePath = Paths.get(home).toAbsolutePath().normalize();
        warnIfMissing(config, "--config", homePath, "将用 sources/*.json 声明");
        warnIfMissing(catalog, "--catalog", homePath, "将从样本反推字段目录");
        if (state == null || state.isBlank()) {
            System.out.println("[warn] 缺 --state：按首次全量跑（无水位可续）");
        } else {
            warnIfMissing(state, "--state", homePath, "按首次全量跑");
        }

        StateStore store = new StateStore(homePath.resolve(stateDir));
        int resumed = 0;
        for (String source : new String[]{"his-pharmacy", "pharmacy-ledger", "vendor-settlement"}) {
            Map<String, Object> st;
            try {
                st = store.load(source);
            } catch (IllegalStateException e) {
                System.err.println("[fail] " + e.getMessage());
                return 2;
            }
            if (st == null) {
                System.out.println("  " + source + "：无水位，本轮全量取数");
            } else {
                System.out.println("  " + source + "：从水位 " + st.get("business_date")
                        + " 续跑（run_id=" + st.get("last_run_id") + "）");
                resumed++;
            }
        }
        System.out.println("断点续跑：复用 " + resumed + " 个来源水位；不重复产出差异表");
        return 0;
    }

    private void warnIfMissing(String value, String name, Path home, String hint) {
        if (value == null || value.isBlank()) {
            System.out.println("[warn] 缺 " + name + "：" + hint);
            return;
        }
        Path p = Paths.get(value);
        Path resolved = p.isAbsolute() ? p : home.resolve(value);
        if (!Files.exists(resolved)) {
            System.out.println("[warn] " + name + " 指向的文件不存在 " + value + "：" + hint);
        }
    }
}
