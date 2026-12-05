package com.nexorin.pharmrecon.terminal;

/**
 * 令牌层的配置类失败。失败分类沿用全局五类之一（此处只可能是 config_error）。
 *
 * <p>令牌缺失属于配置错误，不允许回退到硬编码默认值——那会让画面悄悄走样，
 * 而画面是本产品唯一的界面。
 */
public class TokenException extends RuntimeException {

    private final String failureClass;

    public TokenException(String failureClass, String message) {
        super(message);
        this.failureClass = failureClass;
    }

    public String failureClass() {
        return failureClass;
    }
}
