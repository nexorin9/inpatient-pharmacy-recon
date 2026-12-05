package com.nexorin.pharmrecon.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** 稳定标识：差异号必须同业务日期重跑不变，运行号必须每次不同。 */
public final class Ids {

    private Ids() {
    }

    /**
     * 差异号：业务日期 + 来源 + 来源行号 + 规则号派生，同一业务日期重跑完全一致。
     */
    public static String diffId(String businessDate, String source, int sourceRowNo, String ruleId) {
        String raw = businessDate + "|" + source + "|" + sourceRowNo + "|" + ruleId;
        return "D" + sha256(raw).substring(0, 10);
    }

    /** 运行号：每次运行不同（manifest 只增不改的追加段用） */
    public static String runId(String businessDate, String sourceFingerprint) {
        return "R" + sha256(businessDate + "|" + sourceFingerprint + "|" + System.nanoTime()).substring(0, 12);
    }

    /** 幂等键：业务日期 + 来源指纹，与写回药事处理单的 Idempotency-Key 同源同算法 */
    public static String idempotencyKey(String businessDate, String sourceFingerprint) {
        return sha256(businessDate + "|" + sourceFingerprint);
    }

    public static String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256 实现", e);
        }
    }
}
