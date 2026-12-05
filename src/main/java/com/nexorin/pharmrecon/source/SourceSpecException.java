package com.nexorin.pharmrecon.source;

/**
 * 来源声明/来源接入的配置类失败。失败分类固定用五类之一：
 * config_error / transient_error / permission_denied / decode_error / schema_mismatch。
 */
public class SourceSpecException extends RuntimeException {

    private final String failureClass;

    public SourceSpecException(String failureClass, String message) {
        super(message);
        this.failureClass = failureClass;
    }

    public String failureClass() {
        return failureClass;
    }
}
