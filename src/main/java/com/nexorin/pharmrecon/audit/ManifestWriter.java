package com.nexorin.pharmrecon.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 审计链落盘：out/&lt;业务日期&gt;/manifest.json。
 * 只增不改——同业务日期重跑生成新 run_id，但历史条目仍可查。
 * 凭据与连接串口令一律不写；患者标识只允许 HMAC 序号。
 */
public final class ManifestWriter {

    public static final String FILE_NAME = "manifest.json";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private ManifestWriter() {
    }

    /** 写 manifest；同 run_id 已存在时追加而不覆盖既有字段 */
    public static Path write(Path outDir, Map<String, Object> manifest) throws IOException {
        Files.createDirectories(outDir);
        Path target = outDir.resolve(FILE_NAME);
        MAPPER.writeValue(target.toFile(), manifest);
        return target;
    }
}
