package com.nexorin.pharmrecon.source;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 来源声明加载与校验。缺必填项即报 config_error 并点名缺什么，不猜、不用默认值掩盖。
 */
public final class SourceSpecLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setPropertyNamingStrategy(com.fasterxml.jackson.databind.PropertyNamingStrategies.SNAKE_CASE);

    /** 各连接方式的必填列角色 */
    private static final Map<String, List<String>> REQUIRED_ROLES = Map.of(
            "csv", List.of("drug_text", "quantity", "unit"),
            "xlsx", List.of("drug_text", "quantity", "unit"),
            "jdbc", List.of("drug_text", "quantity"));

    private SourceSpecLoader() {
    }

    /** 加载单个来源声明并校验 */
    public static SourceSpec load(Path file) {
        SourceSpec spec;
        try {
            spec = MAPPER.readValue(file.toFile(), SourceSpec.class);
        } catch (IOException e) {
            throw new SourceSpecException("config_error",
                    "来源声明不是合法 JSON：" + file + "（" + e.getMessage() + "）");
        }
        validate(spec, file);
        return spec;
    }

    /** 加载目录下全部来源声明（按文件名排序，保证顺序稳定） */
    public static List<SourceSpec> loadAll(Path specDir) {
        if (!Files.isDirectory(specDir)) {
            throw new SourceSpecException("config_error", "来源声明目录不存在：" + specDir);
        }
        List<Path> files = new ArrayList<>();
        try (var stream = Files.list(specDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .forEach(files::add);
        } catch (IOException e) {
            throw new SourceSpecException("config_error", "来源声明目录读取失败：" + specDir);
        }
        List<SourceSpec> specs = new ArrayList<>();
        for (Path f : files) {
            specs.add(load(f));
        }
        if (specs.isEmpty()) {
            throw new SourceSpecException("config_error", "来源声明目录里没有 .json：" + specDir);
        }
        return specs;
    }

    private static void validate(SourceSpec spec, Path file) {
        require(isFilled(spec.name), "来源声明缺少 name：" + file);
        require(spec.connection != null && isFilled(spec.connection.type),
                "来源声明缺少 connection.type：" + file);
        String type = spec.connection.type.toLowerCase(Locale.ROOT);
        require(List.of("csv", "xlsx", "jdbc").contains(type),
                "来源声明的 connection.type 不认识（只支持 csv/xlsx/jdbc）：" + file);
        require(spec.columns != null && !spec.columns.isEmpty(),
                "来源声明缺少列角色映射 columns：" + file);
        for (String role : REQUIRED_ROLES.get(type)) {
            String column = spec.columns.get(role);
            require(isFilled(column),
                    "来源声明缺少列角色 '" + role + "'：" + file);
        }
        if ("csv".equals(type) || "xlsx".equals(type)) {
            require(isFilled(spec.connection.file),
                    "来源声明缺少 connection.file：" + file);
        }
    }

    /**
     * 解析来源文件：先查投递目录，再查声明里的回退目录（样例目录）。
     * 两处都没有即报 config_error 并点名文件。
     */
    public static Path resolveFile(SourceSpec spec, Path inputDir, Path home) {
        String name = spec.connection.file;
        Path primary = inputDir.resolve(name);
        if (Files.exists(primary)) {
            return primary;
        }
        if (isFilled(spec.connection.fallbackDir)) {
            Path fallback = home.resolve(spec.connection.fallbackDir).resolve(name);
            if (Files.exists(fallback)) {
                return fallback;
            }
        }
        throw new SourceSpecException("config_error",
                "来源文件不存在：" + name + "（已查投递目录 " + inputDir + "）");
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new SourceSpecException("config_error", message);
        }
    }

    private static boolean isFilled(String s) {
        return s != null && !s.isBlank();
    }
}
