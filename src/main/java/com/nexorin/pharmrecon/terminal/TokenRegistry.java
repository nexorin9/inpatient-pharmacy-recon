package com.nexorin.pharmrecon.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 终端令牌注册表：产品唯一的视觉真源。
 *
 * <p>交付形态是批处理 CLI，终端渲染就是本产品唯一的「界面」，所以色值、列宽、缩进、
 * 数字格式、状态标记、差异标签与四态文案全部定义在 {@code tokens.properties}，
 * 渲染层按名从这里取。
 *
 * <p>两条纪律：
 * <ol>
 *   <li>缺令牌一律抛 {@link TokenException}（config_error），<b>不</b>回退到硬编码默认值；
 *       画面悄悄走样比命令直接失败更难查。</li>
 *   <li>令牌值本身可以含 ANSI 转义序列（存在令牌文件里，不在源码里），
 *       所以渲染源码里不会出现裸转义序列。</li>
 * </ol>
 */
public final class TokenRegistry {

    /** 令牌文件在 classpath 下的路径 */
    public static final String RESOURCE = "tokens.properties";

    /** 版式档位：竖排明细（终端过窄时用） */
    public static final String PROFILE_VERTICAL = "vertical";
    /** 版式档位：窄（80–99 列） */
    public static final String PROFILE_NARROW = "narrow";
    /** 版式档位：标准（100–119 列） */
    public static final String PROFILE_STANDARD = "standard";
    /** 版式档位：宽（120–159 列） */
    public static final String PROFILE_WIDE = "wide";
    /** 版式档位：超宽（≥160 列） */
    public static final String PROFILE_EXTRA_WIDE = "extra-wide";

    // ---- 渲染契约：渲染层要用到的键名，一个不缺 ----

    private static final List<String> COLOR_KEYS = List.of(
            "color.reset", "color.bold", "color.dim", "color.header",
            "color.ok", "color.warn", "color.fail",
            "color.diff-hard", "color.diff-soft", "color.muted", "color.accent");

    private static final List<String> LAYOUT_KEYS = List.of(
            "layout.width.narrow", "layout.width.standard", "layout.width.wide", "layout.width.extra-wide",
            "layout.default.width",
            "layout.indent.summary", "layout.indent.detail", "layout.indent.quote",
            "layout.gap", "layout.truncate.marker", "layout.separator", "layout.summary.top-n");

    private static final List<String> COLUMN_KEYS = List.of(
            "col.width.index", "col.width.diff-type", "col.width.drug", "col.width.code",
            "col.width.quantity", "col.width.unit", "col.width.batch", "col.width.rule",
            "col.width.source", "col.width.quote", "col.width.source-name", "col.width.basis",
            "col.min.drug", "col.min.source", "col.min.basis", "col.min.quote");

    private static final List<String> HEADER_KEYS = List.of(
            "col.header.index", "col.header.diff-type", "col.header.drug", "col.header.code",
            "col.header.quantity-ledger", "col.header.quantity-vendor", "col.header.quantity-his",
            "col.header.unit", "col.header.batch", "col.header.rule",
            "col.header.basis", "col.header.source", "col.header.quote");

    private static final List<String> FORMAT_KEYS = List.of(
            "format.quantity.scale", "format.quantity.strip-trailing-zeros", "format.quantity.grouping",
            "format.align.numeric", "format.align.text",
            "format.datetime.pattern", "format.date.pattern", "format.source.quote.max");

    private static final List<String> STATUS_KEYS = List.of(
            "status.ok", "status.warn", "status.fail");

    private static final List<String> DIFF_KEYS = List.of(
            "diff.quantity.label", "diff.quantity.short", "diff.quantity.color",
            "diff.unit.label", "diff.unit.short", "diff.unit.color",
            "diff.batch.label", "diff.batch.short", "diff.batch.color",
            "diff.time.label", "diff.time.short", "diff.time.color",
            "diff.substitute.label", "diff.substitute.short", "diff.substitute.color",
            "diff.undecidable.label", "diff.undecidable.short", "diff.undecidable.color");

    private static final List<String> LABEL_KEYS = List.of(
            "label.source", "label.source.dirty", "label.source.note",
            "label.summary.diff", "label.summary.deferred", "label.summary.unmatched",
            "label.deferred", "label.export",
            "label.basis", "label.origin", "label.ledger", "label.settlement",
            "label.batch", "label.empty", "label.unit", "label.detail");

    private static final List<String> COPY_KEYS = List.of(
            "copy.empty.title", "copy.empty.hint",
            "copy.error.title", "copy.error.hint",
            "copy.loading.title", "copy.loading.hint",
            "copy.full.title", "copy.full.hint", "copy.more");

    /** 渲染契约：渲染层依赖的全部令牌键 */
    public static final List<String> REQUIRED_KEYS = List.of(
            COLOR_KEYS, LAYOUT_KEYS, COLUMN_KEYS, HEADER_KEYS, FORMAT_KEYS, STATUS_KEYS,
            DIFF_KEYS, LABEL_KEYS, COPY_KEYS)
            .stream().flatMap(List::stream).toList();

    /**
     * 差异类型规范口径 → 令牌里的英文短名。
     *
     * <p>规范口径（数量差 / 单位换算差 / …）是业务口径，定义在规则层与差异表里；
     * 短名只用于拼令牌键，不进任何产物文件。
     */
    private static final Map<String, String> DIFF_SLUGS = Map.of(
            "数量差", "quantity",
            "单位换算差", "unit",
            "批次差", "batch",
            "时点差", "time",
            "串换", "substitute",
            "不可判定", "undecidable");

    /**
     * 差异类型的画面分组顺序。
     *
     * <p>摘要区块按这个顺序分组：硬差异在前、判不了的在后，保管员从上往下扫就能分清
     * 「今天必须处理什么」和「今天要问谁」。
     */
    public static final List<String> DIFF_ORDER = List.of(
            "数量差", "单位换算差", "批次差", "时点差", "串换", "不可判定");

    /** 差异类型的画面顺序号；未登记的口径排在最后 */
    public int diffOrder(String canonicalLabel) {
        int index = DIFF_ORDER.indexOf(canonicalLabel);
        return index < 0 ? DIFF_ORDER.size() : index;
    }

    private final Map<String, String> values;

    private TokenRegistry(Map<String, String> values) {
        this.values = values;
    }

    /** 从 classpath 加载令牌并校验完整性 */
    public static TokenRegistry load() {
        try (InputStream in = TokenRegistry.class.getResourceAsStream("/" + RESOURCE)) {
            if (in == null) {
                throw new TokenException("config_error",
                        "令牌文件缺失：" + RESOURCE + "（应在 classpath 根下）");
            }
            Properties props = new Properties();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            return load(props);
        } catch (IOException e) {
            throw new TokenException("config_error",
                    "令牌文件读取失败：" + RESOURCE + "（" + e.getMessage() + "）");
        }
    }

    /** 校验完整性后装载；缺任一必需令牌即抛配置错误 */
    public static TokenRegistry load(Properties props) {
        TokenRegistry registry = of(props);
        List<String> missing = registry.missingRequiredKeys();
        if (!missing.isEmpty()) {
            throw new TokenException("config_error",
                    "令牌缺失（" + missing.size() + " 项）：" + String.join("、", missing));
        }
        return registry;
    }

    /** 装载但不校验（供测试构造「缺令牌」样例） */
    public static TokenRegistry of(Properties props) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String name : props.stringPropertyNames()) {
            map.put(name, props.getProperty(name));
        }
        return new TokenRegistry(map);
    }

    /** 缺哪些必需令牌（空列表表示齐全） */
    public List<String> missingRequiredKeys() {
        List<String> missing = new ArrayList<>();
        for (String key : REQUIRED_KEYS) {
            String value = values.get(key);
            if (value == null || value.isBlank()) {
                missing.add(key);
            }
        }
        return missing;
    }

    /** 按名取值；缺令牌抛配置错误，不回退默认值 */
    public String get(String key) {
        String value = values.get(key);
        if (value == null || value.isBlank()) {
            throw new TokenException("config_error", "令牌缺失：" + key + "（" + RESOURCE + "）");
        }
        return value;
    }

    /** 取整数令牌 */
    public int getInt(String key) {
        String raw = get(key).trim();
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new TokenException("config_error", "令牌不是整数：" + key + "=" + raw);
        }
    }

    /** 取布尔令牌 */
    public boolean getBoolean(String key) {
        String raw = get(key).trim();
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        throw new TokenException("config_error", "令牌不是布尔值：" + key + "=" + raw);
    }

    /**
     * 终端宽度 → 版式档位。
     *
     * <p>取「不大于该宽度的最大断点」；小于最窄断点时返回 {@link #PROFILE_VERTICAL}，
     * 由渲染层改走竖排明细（每条差异一块，不排成表）。
     */
    public String widthProfile(int terminalWidth) {
        if (terminalWidth < getInt("layout.width.narrow")) {
            return PROFILE_VERTICAL;
        }
        if (terminalWidth >= getInt("layout.width.extra-wide")) {
            return PROFILE_EXTRA_WIDE;
        }
        if (terminalWidth >= getInt("layout.width.wide")) {
            return PROFILE_WIDE;
        }
        if (terminalWidth >= getInt("layout.width.standard")) {
            return PROFILE_STANDARD;
        }
        return PROFILE_NARROW;
    }

    /** 探测终端宽度：环境变量 COLUMNS 优先，探测不到用令牌里的默认宽度 */
    public int detectTerminalWidth() {
        String cols = System.getenv("COLUMNS");
        if (cols != null && !cols.isBlank()) {
            try {
                return Integer.parseInt(cols.trim());
            } catch (NumberFormatException ignored) {
                // 落到令牌默认值
            }
        }
        return getInt("layout.default.width");
    }

    /** 差异类型规范口径 → 令牌短名；未登记的口径抛配置错误（不静默按未知处理） */
    public String diffSlug(String canonicalLabel) {
        String slug = DIFF_SLUGS.get(canonicalLabel);
        if (slug == null) {
            throw new TokenException("config_error", "未登记的差异类型口径：" + canonicalLabel);
        }
        return slug;
    }

    /** 差异类型的规范口径（导出包与差异表里用的正式叫法） */
    public String diffLabel(String canonicalLabel) {
        return get("diff." + diffSlug(canonicalLabel) + ".label");
    }

    /** 差异类型的终端短标签（窄终端用） */
    public String diffShortLabel(String canonicalLabel) {
        return get("diff." + diffSlug(canonicalLabel) + ".short");
    }

    /** 差异类型的语义色令牌键（color.* ） */
    public String diffColorKey(String canonicalLabel) {
        return get("diff." + diffSlug(canonicalLabel) + ".color");
    }

    /** 全部已装载的令牌键（供体检与文档核对） */
    public List<String> keys() {
        return List.copyOf(values.keySet());
    }
}
