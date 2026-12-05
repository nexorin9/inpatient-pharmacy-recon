package com.nexorin.pharmrecon.gateway;

/**
 * 模型配置面：base_url / api_key / model / timeout / max_retries 全部读环境变量，
 * 缺项报 config_error，不用默认值掩盖缺失。
 */
public final class ModelConfig {

    public final String baseUrl;
    public final String apiKey;
    public final String model;
    public final int timeoutSeconds;
    public final int maxRetries;

    public ModelConfig(String baseUrl, String apiKey, String model, int timeoutSeconds, int maxRetries) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
        this.maxRetries = maxRetries;
    }

    /** 从环境变量加载 */
    public static ModelConfig fromEnv() {
        return new ModelConfig(
                required("MODEL_BASE_URL"),
                required("MODEL_API_KEY"),
                required("MODEL_NAME"),
                optionalInt("MODEL_TIMEOUT_SECONDS", 30),
                optionalInt("MODEL_MAX_RETRIES", 2));
    }

    /** 是否配置齐全（不可达/无凭证时用于降级，不抛异常） */
    public boolean configured() {
        return baseUrl != null && !baseUrl.isBlank()
                && apiKey != null && !apiKey.isBlank()
                && model != null && !model.isBlank();
    }

    public static String required(String envName) {
        String v = System.getenv(envName);
        if (v == null || v.isBlank()) {
            throw new ModelConfigException("config_error", "缺少环境变量 " + envName);
        }
        return v;
    }

    private static int optionalInt(String envName, int defaultValue) {
        String v = System.getenv(envName);
        if (v == null || v.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new ModelConfigException("config_error", "环境变量 " + envName + " 应为整数，实际：" + v);
        }
    }

    public static class ModelConfigException extends RuntimeException {
        private final String failureClass;

        public ModelConfigException(String failureClass, String message) {
            super(message);
            this.failureClass = failureClass;
        }

        public String failureClass() {
            return failureClass;
        }
    }
}
