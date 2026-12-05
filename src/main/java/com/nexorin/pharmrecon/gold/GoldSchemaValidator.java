package com.nexorin.pharmrecon.gold;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * 金标准夹具 schema 校验器：校验必备字段齐全、verdict 取值合法、双人标注与裁定存在。
 * 金标准是判定质量的第一道闸门，先定 truth 再写规则。
 */
public final class GoldSchemaValidator {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> ALLOWED_VERDICTS = Set.of(
            "一致", "数量差", "单位换算差", "批次差", "时点差", "串换", "不可判定");

    /** 校验结果 */
    public record Summary(int total, int positive, int negative, double negativeRatio) {
    }

    /** 校验单个 case 文件，返回是否合法；不合法抛异常并点名 case_id 与字段 */
    public static boolean validateCase(Path file) {
        JsonNode n;
        try {
            n = MAPPER.readTree(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new IllegalArgumentException("金标准不是合法 JSON：" + file, e);
        }
        String id = n.path("case_id").asText("");
        require(!id.isBlank(), file, "case_id");
        require(n.has("input") && !n.path("input").isMissingNode(), file, "input");
        String verdict = n.path("expected_verdict").asText("");
        require(ALLOWED_VERDICTS.contains(verdict), file, "expected_verdict（实际 " + verdict + "）");
        String basis = n.path("expected_basis").asText("");
        require(!basis.isBlank(), file, "expected_basis");
        require(n.has("is_negative") && n.path("is_negative").isBoolean(), file, "is_negative");
        JsonNode ann = n.path("annotation");
        require(ann.has("annotator_a") && ann.has("annotator_b"), file, "双人标注 annotator_a/annotator_b");
        require(ann.has("adjudicated"), file, "第三方裁定 adjudicated");
        return true;
    }

    /** 校验整个金标准目录，返回统计 */
    public static Summary validateAll(Path casesDir) throws IOException {
        List<Path> files;
        try (var s = Files.list(casesDir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException("金标准目录为空：" + casesDir);
        }
        int neg = 0;
        for (Path f : files) {
            validateCase(f);
            if (MAPPER.readTree(Files.readAllBytes(f)).path("is_negative").asBoolean()) {
                neg++;
            }
        }
        int total = files.size();
        return new Summary(total, total - neg, neg, (double) neg / total);
    }

    private static void require(boolean ok, Path file, String field) {
        if (!ok) {
            throw new IllegalArgumentException("金标准缺字段/非法 " + field + "：" + file);
        }
    }
}
