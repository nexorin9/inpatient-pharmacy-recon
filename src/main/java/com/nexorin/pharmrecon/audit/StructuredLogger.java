package com.nexorin.pharmrecon.audit;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 结构化日志（id13）：每行含 run_id / source / 阶段 / 结果 / 耗时，与错误码表对齐。
 * 每轮会话独立时间戳日志文件，不共用累计日志。
 */
public final class StructuredLogger {

    private final Path logDir;
    private final String runId;
    private final Path file;
    private final List<String> lines = new ArrayList<>();

    public StructuredLogger(Path logDir, String runId) throws IOException {
        this.logDir = logDir;
        this.runId = runId;
        Files.createDirectories(logDir);
        String stamp = LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        this.file = logDir.resolve("pharm-recon-" + stamp + "-" + runId + ".log");
    }

    /** 记录一行：run_id|source|阶段|结果|耗时ms|错误码|消息 */
    public void log(String source, String phase, String result, long durationMs, String errorCode, String message) {
        String line = String.join("|",
                runId,
                source == null ? "-" : source,
                phase,
                result,
                String.valueOf(durationMs),
                errorCode == null ? "-" : errorCode,
                message == null ? "" : message.replace('|', '/'));
        lines.add(line);
    }

    /** 刷盘 */
    public void flush() throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            for (String line : lines) {
                w.write(line);
                w.newLine();
            }
        }
    }

    public Path file() {
        return file;
    }

    public List<String> lines() {
        return List.copyOf(lines);
    }
}
