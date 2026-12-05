package com.nexorin.pharmrecon.state;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 增量水位：state/&lt;source&gt;.state.json 记业务日期、来源指纹、水位时间与上次 run_id；只增不改。
 * 水位 = 业务日期 + 来源指纹；同日重跑不前移，跨日才前移。
 */
public final class StateStore {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Path stateDir;

    public StateStore(Path stateDir) {
        this.stateDir = stateDir;
    }

    /** 读取水位；文件损坏报 config_error，不静默当空 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> load(String source) {
        Path file = fileOf(source);
        if (!Files.exists(file)) {
            return null;
        }
        try {
            String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            return MAPPER.readValue(content, Map.class);
        } catch (IOException e) {
            throw new IllegalStateException("config_error：state 文件损坏 " + file + "（" + e.getMessage()
                    + "），请按首次全量跑", e);
        }
    }

    /** 是否命中同一业务日期（同日重跑判定） */
    public boolean sameBusinessDate(String source, String businessDate, String fingerprint) {
        Map<String, Object> st = load(source);
        if (st == null) {
            return false;
        }
        return businessDate.equals(st.get("business_date")) && fingerprint.equals(st.get("source_fingerprint"));
    }

    /** 写入/前移水位；同日重跑保持不变（只增不改） */
    public void save(String source, String businessDate, String fingerprint, String runId) throws IOException {
        Files.createDirectories(stateDir);
        Map<String, Object> st = load(source);
        if (st == null) {
            st = new LinkedHashMap<>();
        }
        if (!sameBusinessDate(source, businessDate, fingerprint)) {
            st.put("business_date", businessDate);
            st.put("source_fingerprint", fingerprint);
            st.put("watermark_at", java.time.LocalDateTime.now().toString());
        }
        st.put("last_run_id", runId);
        MAPPER.writeValue(fileOf(source).toFile(), st);
    }

    private Path fileOf(String source) {
        return stateDir.resolve(source + ".state.json");
    }
}
