package com.nexorin.pharmrecon.cli;

import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.Callable;

/** sources 子命令：列出已声明来源及其连接方式、列角色数、凭据变量名（不含值） */
@Command(name = "sources", description = "列出已声明的三份来源")
public class SourcesCommand implements Callable<Integer> {

    @Option(names = "--home", defaultValue = ".", description = "项目根目录")
    String home;

    @Option(names = "--spec-dir", defaultValue = "sources", description = "来源声明目录")
    String specDir;

    @Override
    public Integer call() {
        Path homePath = Paths.get(home).toAbsolutePath().normalize();
        List<SourceSpec> specs = SourceSpecLoader.loadAll(homePath.resolve(specDir));
        System.out.println("已声明来源 " + specs.size() + " 份：");
        for (SourceSpec s : specs) {
            System.out.println("  " + s.name + " [" + s.connection.type + "] " + s.displayName
                    + "；列角色 " + s.columns.size() + "；增量键 " + s.incrementalKey);
        }
        return 0;
    }
}
