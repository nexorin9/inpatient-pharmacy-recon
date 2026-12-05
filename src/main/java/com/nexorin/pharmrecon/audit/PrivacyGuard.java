package com.nexorin.pharmrecon.audit;

import com.nexorin.pharmrecon.util.Ids;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 隐私不变量（id13）：患者标识一律 HMAC-SHA256(业务日期 + 住院号 + 盐) 截断 12 位；
 * 导出包扫描器检出患者可识别字段即失败。
 */
public final class PrivacyGuard {

    /** 患者可识别字段模式：真实住院号（非 SAMPLE-/STRESS- 前缀的纯数字串）、姓名标签 */
    private static final Pattern REAL_IP_NO = Pattern.compile("(?<![A-Za-z0-9-])[0-9]{8,12}(?![A-Za-z0-9-])");
    private static final Pattern NAME_LABEL = Pattern.compile("(患者姓名|病人姓名|姓名[:：]\\s*[^,，\\s]{2,4})");

    private final String salt;

    public PrivacyGuard(String salt) {
        this.salt = salt == null || salt.isBlank() ? "pharm-recon-default-salt" : salt;
    }

    /** HMAC-SHA256(业务日期 + 住院号 + 盐) 截断 12 位 */
    public String patientSeq(String businessDate, String inpatientNo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] bytes = mac.doFinal((businessDate + "|" + inpatientNo).getBytes(StandardCharsets.UTF_8));
            String hex = Base64.getEncoder().encodeToString(bytes).replaceAll("[^a-zA-Z0-9]", "");
            return hex.length() >= 12 ? hex.substring(0, 12) : hex;
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }

    /** 扫描一批导出包文本，返回可识别字段命中（空列表=合规） */
    public List<String> scan(List<String> contents) {
        List<String> hits = new java.util.ArrayList<>();
        for (String content : contents) {
            if (content == null) {
                continue;
            }
            var m = REAL_IP_NO.matcher(content);
            while (m.find()) {
                hits.add("疑似住院号：" + m.group());
            }
            var n = NAME_LABEL.matcher(content);
            while (n.find()) {
                hits.add("疑似患者姓名：" + n.group());
            }
        }
        return hits;
    }

    /** 检出即抛错（写入导出包前的隐私闸门） */
    public void requireClean(List<String> contents) {
        List<String> hits = scan(contents);
        if (!hits.isEmpty()) {
            throw new IllegalStateException("privacy_violation：导出包含患者可识别字段：" + String.join("；", hits));
        }
    }
}
