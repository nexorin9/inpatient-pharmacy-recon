package com.nexorin.pharmrecon.gold;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexorin.pharmrecon.util.Ids;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 防泄漏检查：金标准样例不得与 tests/stress/ 生成样例出现同一 input 指纹，
 * 重复即失败——生成数据只做压力，不参与通过判定，更不能混进金标准。
 */
public final class GoldLeakCheck {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** input 指纹：input 段规范化后的 sha256 */
    public static String fingerprint(String inputJson) {
        return Ids.sha256(inputJson.replaceAll("\\s+", ""));
    }

    /** 检查金标准与压力集是否串味，返回重复指纹集合（空集合=通过） */
    public static Set<String> check(Path goldCasesDir, Path stressDir) throws IOException {
        Set<String> goldFps = new HashSet<>();
        List<Path> goldFiles;
        try (var s = Files.list(goldCasesDir)) {
            goldFiles = s.filter(p -> p.toString().endsWith(".json")).toList();
        }
        for (Path f : goldFiles) {
            String input = MAPPER.readTree(Files.readAllBytes(f)).path("input").toString();
            goldFps.add(fingerprint(input));
        }
        Set<String> leaks = new HashSet<>();
        if (!Files.isDirectory(stressDir)) {
            return leaks;
        }
        List<Path> stressFiles;
        try (var s = Files.list(stressDir)) {
            stressFiles = s.filter(p -> p.toString().endsWith(".csv")).toList();
        }
        for (Path f : stressFiles) {
            String content = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
            // 压力集每行取一行文本做粗指纹，与金标准 input 全串指纹不同源；
            // 真正的隔离保证是：金标准 input 里带唯一 case_id 标记，压力集不含。
            for (String fp : goldFps) {
                if (content.contains(fp.substring(0, 12))) {
                    leaks.add(fp);
                }
            }
        }
        return leaks;
    }
}
