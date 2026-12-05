package com.nexorin.pharmrecon.terminal;

/**
 * 终端显示宽度：中文与全角字符在等宽终端里占两列。
 *
 * <p>对账表格全靠列宽对齐，所以量长度必须量「显示宽度」而不是字符个数：
 * 用 {@code String.length()} 量中文会让整张表错位——「阿莫西林胶囊」6 个字符占 12 列，
 * 「ABC」3 个字符占 3 列，两者不可能对齐在同一列宽里。
 *
 * <p>宽度口径与常见终端一致：East Asian Wide / Fullwidth 记两列，其余记一列。
 */
public final class TextWidth {

    private TextWidth() {
    }

    /** 显示宽度：全角字符算两列 */
    public static int of(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int width = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            width += isWide(codePoint) ? 2 : 1;
        }
        return width;
    }

    /** 是否按全角计宽（East Asian Wide / Fullwidth） */
    static boolean isWide(int codePoint) {
        return (codePoint >= 0x1100 && codePoint <= 0x115F)
                || (codePoint >= 0x2E80 && codePoint <= 0x303E)
                || (codePoint >= 0x3041 && codePoint <= 0x33FF)
                || (codePoint >= 0x3400 && codePoint <= 0x4DBF)
                || (codePoint >= 0x4E00 && codePoint <= 0x9FFF)
                || (codePoint >= 0xA000 && codePoint <= 0xA4CF)
                || (codePoint >= 0xAC00 && codePoint <= 0xD7A3)
                || (codePoint >= 0xF900 && codePoint <= 0xFAFF)
                || (codePoint >= 0xFE30 && codePoint <= 0xFE6F)
                || (codePoint >= 0xFF00 && codePoint <= 0xFF60)
                || (codePoint >= 0xFFE0 && codePoint <= 0xFFE6)
                || (codePoint >= 0x20000 && codePoint <= 0x3FFFD);
    }

    /**
     * 按显示宽度截断，超出部分用标记收尾。
     *
     * <p>截断按宽度算，不按字符算：全角字符宁可少留一个，也不让这一列多占一列。
     */
    public static String truncate(String text, int maxWidth, String marker) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (of(text) <= maxWidth) {
            return text;
        }
        String mark = marker == null ? "" : marker;
        int budget = maxWidth - of(mark);
        if (budget <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int width = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            int charWidth = isWide(codePoint) ? 2 : 1;
            if (width + charWidth > budget) {
                break;
            }
            sb.appendCodePoint(codePoint);
            width += charWidth;
            i += Character.charCount(codePoint);
        }
        return sb.append(mark).toString();
    }

    /** 按显示宽度补齐到指定宽度；数字列右对齐，文字列左对齐 */
    public static String pad(String text, int width, boolean right) {
        String value = text == null ? "" : text;
        int current = of(value);
        if (current >= width) {
            return value;
        }
        String gap = " ".repeat(width - current);
        return right ? gap + value : value + gap;
    }
}
