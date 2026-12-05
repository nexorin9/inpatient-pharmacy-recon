package com.nexorin.pharmrecon.source;

import java.util.Map;

/**
 * 凭据解析：只从环境变量读，值不落日志、不落配置、不进 manifest。
 * 环境变量缺失时报 config_error 并点名变量名。
 * 对照参考实现 ci_credentials/main.py 的 SecretsManager 取值语义。
 */
public final class CredentialResolver {

    /** 凭据缺失异常 */
    public static class CredentialException extends RuntimeException {
        private final String variableName;

        public CredentialException(String variableName) {
            super("缺少环境变量 " + variableName + "（凭据只从环境变量读，不落配置明文）");
            this.variableName = variableName;
        }

        public String variableName() {
            return variableName;
        }
    }

    /** 解析单份声明的全部凭据变量：用途 → 值 */
    public static Map<String, String> resolve(SourceSpec spec) {
        Map<String, String> values = new java.util.LinkedHashMap<>();
        if (spec.credentialEnv == null) {
            return values;
        }
        for (Map.Entry<String, String> e : spec.credentialEnv.entrySet()) {
            String envName = e.getValue();
            String v = System.getenv(envName);
            if (v == null || v.isBlank()) {
                throw new CredentialException(envName);
            }
            values.put(e.getKey(), v);
        }
        return values;
    }

    /** 列出声明里用到的全部环境变量名（不含值），供 .env.example 与 manifest 元信息 */
    public static String[] envNames(SourceSpec spec) {
        if (spec.credentialEnv == null) {
            return new String[0];
        }
        return spec.credentialEnv.values().toArray(new String[0]);
    }
}
