package com.nexorin.pharmrecon.model;

import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.util.Ids;

import java.util.List;

/**
 * 来源指纹：声明内容（连接方式 / 列角色 / 凭据环境变量名 / 换算基准）的稳定哈希。
 * 只含声明结构与环境变量名，不含任何口令明文。供 state 水位与幂等键使用。
 */
public final class SourceFingerprint {

    private SourceFingerprint() {
    }

    /** 单份来源声明的指纹 */
    public static String of(SourceSpec spec) {
        StringBuilder sb = new StringBuilder();
        sb.append(spec.name).append('|');
        sb.append(spec.connection == null ? "" : spec.connection.type).append('|');
        sb.append(spec.incrementalKey == null ? "" : spec.incrementalKey).append('|');
        if (spec.columns != null) {
            spec.columns.forEach((k, v) -> sb.append(k).append('=').append(v).append(';'));
        }
        if (spec.credentialEnv != null) {
            spec.credentialEnv.keySet().stream().sorted()
                    .forEach(k -> sb.append("env:").append(k).append('=').append(spec.credentialEnv.get(k)).append(';'));
        }
        return Ids.sha256(sb.toString());
    }

    /** 多份来源声明合成一个指纹（按声明顺序，顺序稳定） */
    public static String ofAll(List<SourceSpec> specs) {
        StringBuilder sb = new StringBuilder();
        for (SourceSpec spec : specs) {
            sb.append(spec.name).append('#').append(of(spec)).append(';');
        }
        return Ids.sha256(sb.toString());
    }
}
