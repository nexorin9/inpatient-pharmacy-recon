package com.nexorin.pharmrecon.submit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 写回前置闸门（id12）：confirmed.csv 加载校验（diff_id / verdict_keep / remark）。
 * 无确认文件 → submit 拒绝执行；未知 diff_id 拒绝并点名；写回项必须是 diff-table.csv 中
 * 存在且 verdict_keep=true 的条目——模型生成但未被勾选的条目一律不得进入写回体。
 */
public final class ConfirmationLoader {

    /** 一条确认 */
    public record Confirmation(String diffId, boolean keep, String remark) {
    }

    /** 闸门结果 */
    public record Gate(Set<String> acceptedIds, List<String> rejectedReasons) {
        public boolean ok() {
            return rejectedReasons.isEmpty();
        }
    }

    /** 加载 confirmed.csv；缺文件抛异常（submit 据此非零退出） */
    public static List<Confirmation> load(Path file) {
        if (!Files.exists(file)) {
            throw new IllegalStateException("config_error：缺少人工确认文件 " + file
                    + "（submit 拒绝执行；请先由保管员逐条勾选生成 confirmed.csv）");
        }
        List<Confirmation> out = new ArrayList<>();
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.isEmpty()) {
                return out;
            }
            String[] header = split(lines.get(0));
            int idxId = index(header, "diff_id");
            int idxKeep = index(header, "verdict_keep");
            int idxRemark = index(header, "remark");
            if (idxId < 0) {
                throw new IllegalStateException("config_error：confirmed.csv 缺 diff_id 列");
            }
            for (int i = 1; i < lines.size(); i++) {
                String line = lines.get(i).strip();
                if (line.isEmpty()) {
                    continue;
                }
                String[] cells = split(line);
                String id = get(cells, idxId);
                if (id == null || id.isBlank()) {
                    throw new IllegalStateException("config_error：confirmed.csv 第 " + (i + 1) + " 行缺 diff_id");
                }
                String keepRaw = get(cells, idxKeep);
                boolean keep = keepRaw != null && (keepRaw.equalsIgnoreCase("true")
                        || keepRaw.equals("1") || keepRaw.equals("是"));
                out.add(new Confirmation(id.trim(), keep, get(cells, idxRemark)));
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("config_error：confirmed.csv 读取失败：" + e.getMessage(), e);
        }
        return out;
    }

    /** 写回前置闸门：逐条校验 diff_id 存在于 diff-table 且 verdict_keep=true */
    public static Gate gate(List<Confirmation> confirmations, Set<String> knownDiffIds) {
        Set<String> accepted = new LinkedHashSet<>();
        List<String> rejected = new ArrayList<>();
        for (Confirmation c : confirmations) {
            if (!knownDiffIds.contains(c.diffId())) {
                rejected.add("未知 diff_id " + c.diffId() + "（不在 diff-table.csv 中）");
            } else if (!c.keep()) {
                rejected.add("diff_id " + c.diffId() + " verdict_keep=false，不进入写回体");
            } else {
                accepted.add(c.diffId());
            }
        }
        return new Gate(accepted, rejected);
    }

    private static String[] split(String line) {
        return Arrays.stream(line.split(",", -1))
                .map(s -> s.replaceAll("^\"", "").replaceAll("\"$", "").trim())
                .toArray(String[]::new);
    }

    private static int index(String[] header, String name) {
        for (int i = 0; i < header.length; i++) {
            if (name.equals(header[i])) {
                return i;
            }
        }
        return -1;
    }

    private static String get(String[] cells, int idx) {
        return idx >= 0 && idx < cells.length ? cells[idx] : null;
    }
}
