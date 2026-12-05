package com.nexorin.pharmrecon.terminal;

/**
 * 终端着色器：把令牌里的语义色套到文字上。
 *
 * <p>源码里不写 ANSI 转义序列——序列全部来自 {@code tokens.properties}；
 * 关色时（重定向到文件、CI、NO_COLOR）整段直出，产物文件与日志里不留控制字符。
 */
public final class ConsoleStyle {

    private final TokenRegistry tokens;
    private final boolean colorEnabled;

    private ConsoleStyle(TokenRegistry tokens, boolean colorEnabled) {
        this.tokens = tokens;
        this.colorEnabled = colorEnabled;
    }

    /** 按运行环境决定是否着色：非交互终端、NO_COLOR、TERM=dumb 时关色 */
    public static ConsoleStyle create(TokenRegistry tokens) {
        boolean enabled = System.console() != null
                && System.getenv("NO_COLOR") == null
                && !"dumb".equals(System.getenv("TERM"));
        return new ConsoleStyle(tokens, enabled);
    }

    /** 显式指定是否着色（测试用） */
    public static ConsoleStyle create(TokenRegistry tokens, boolean colorEnabled) {
        return new ConsoleStyle(tokens, colorEnabled);
    }

    public boolean colorEnabled() {
        return colorEnabled;
    }

    public TokenRegistry tokens() {
        return tokens;
    }

    /**
     * 用语义色包裹一段文字。
     *
     * @param colorKey 语义色令牌键（形如 color.ok）
     */
    public String paint(String colorKey, String text) {
        if (text == null) {
            return "";
        }
        if (!colorEnabled || text.isEmpty()) {
            return text;
        }
        return tokens.get(colorKey) + text + tokens.get("color.reset");
    }

    /** 来源状态标记：[ok] / [warn] / [fail]，语义色随状态 */
    public String marker(String status) {
        String text = tokens.get("status." + status);
        return paint("color." + status, text);
    }

    /** 差异类型的规范口径标签（带语义色） */
    public String diffLabel(String canonicalLabel) {
        return paint(tokens.diffColorKey(canonicalLabel), tokens.diffLabel(canonicalLabel));
    }

    /** 差异类型的终端短标签（带语义色，窄终端用） */
    public String diffShortLabel(String canonicalLabel) {
        return paint(tokens.diffColorKey(canonicalLabel), tokens.diffShortLabel(canonicalLabel));
    }

    /** 次要文字（来源路径、依据全文等） */
    public String muted(String text) {
        return paint("color.muted", text);
    }

    /** 弱化文字（来源文件路径等需要看得见、但不该抢主线的说明） */
    public String dim(String text) {
        return paint("color.dim", text);
    }

    /** 画面主角元素（批次标题、导出包路径） */
    public String accent(String text) {
        return paint("color.accent", text);
    }
}
