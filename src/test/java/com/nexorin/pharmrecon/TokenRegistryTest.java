package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.terminal.ConsoleStyle;
import com.nexorin.pharmrecon.terminal.TokenException;
import com.nexorin.pharmrecon.terminal.TokenRegistry;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 令牌层回归：令牌齐全、缺令牌报错、宽列断点取值。
 *
 * <p>令牌层是终端渲染的唯一视觉真源，所以它自己的失败方式必须确定：
 * 缺令牌就报错，绝不悄悄回退到硬编码默认值。
 */
class TokenRegistryTest {

    private static final Path HOME = Paths.get("").toAbsolutePath().normalize();

    /** 读一份令牌文件副本，供「缺令牌」用例改造 */
    private Properties tokenProps() throws IOException {
        try (InputStream in = TokenRegistry.class.getResourceAsStream("/" + TokenRegistry.RESOURCE)) {
            assertNotNull(in, "令牌文件应在 classpath 下：" + TokenRegistry.RESOURCE);
            Properties props = new Properties();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            return props;
        }
    }

    @Test
    void 令牌齐全且渲染契约一个不缺() throws IOException {
        TokenRegistry tokens = TokenRegistry.load();
        assertTrue(tokens.missingRequiredKeys().isEmpty(),
                "必需令牌不应有缺项，实际缺：" + tokens.missingRequiredKeys());
        assertTrue(TokenRegistry.REQUIRED_KEYS.size() >= 60,
                "渲染契约键数应覆盖全部令牌组，实际 " + TokenRegistry.REQUIRED_KEYS.size());
        for (String key : TokenRegistry.REQUIRED_KEYS) {
            assertFalse(tokens.get(key).isBlank(), "令牌不应为空值：" + key);
        }
        // 令牌文件里的键必须与契约一致：不多不少
        List<String> extra = tokens.keys().stream()
                .filter(k -> !TokenRegistry.REQUIRED_KEYS.contains(k))
                .toList();
        assertTrue(extra.isEmpty(), "令牌文件里出现了契约外的键：" + extra);
        assertEquals(tokenProps().size(), tokens.keys().size(), "装载的令牌数应与文件一致");
    }

    @Test
    void 缺令牌抛配置错误而不是回退默认值() throws IOException {
        Properties props = tokenProps();
        props.remove("color.ok");
        props.remove("layout.width.narrow");

        TokenException error = assertThrows(TokenException.class, () -> TokenRegistry.load(props));
        assertEquals("config_error", error.failureClass(), "缺令牌属于配置类失败");
        assertTrue(error.getMessage().contains("color.ok"), "报错应点名缺失的令牌，实际：" + error.getMessage());
        assertTrue(error.getMessage().contains("layout.width.narrow"), "报错应点名缺失的令牌");

        // 不校验装载后按名取值同样要报错，而不是回退默认值
        TokenRegistry partial = TokenRegistry.of(props);
        TokenException onGet = assertThrows(TokenException.class, () -> partial.get("color.ok"));
        assertTrue(onGet.getMessage().contains("color.ok"));
        assertThrows(TokenException.class, () -> partial.getInt("layout.width.narrow"));
    }

    @Test
    void 宽列断点取值正确() {
        TokenRegistry tokens = TokenRegistry.load();
        assertEquals(80, tokens.getInt("layout.width.narrow"));
        assertEquals(100, tokens.getInt("layout.width.standard"));
        assertEquals(120, tokens.getInt("layout.width.wide"));
        assertEquals(160, tokens.getInt("layout.width.extra-wide"));

        assertEquals(TokenRegistry.PROFILE_VERTICAL, tokens.widthProfile(60));
        assertEquals(TokenRegistry.PROFILE_VERTICAL, tokens.widthProfile(79));
        assertEquals(TokenRegistry.PROFILE_NARROW, tokens.widthProfile(80));
        assertEquals(TokenRegistry.PROFILE_NARROW, tokens.widthProfile(99));
        assertEquals(TokenRegistry.PROFILE_STANDARD, tokens.widthProfile(100));
        assertEquals(TokenRegistry.PROFILE_STANDARD, tokens.widthProfile(119));
        assertEquals(TokenRegistry.PROFILE_WIDE, tokens.widthProfile(120));
        assertEquals(TokenRegistry.PROFILE_WIDE, tokens.widthProfile(159));
        assertEquals(TokenRegistry.PROFILE_EXTRA_WIDE, tokens.widthProfile(160));
        assertEquals(TokenRegistry.PROFILE_EXTRA_WIDE, tokens.widthProfile(240));
    }

    @Test
    void 差异类型标签与状态标记都有令牌() {
        TokenRegistry tokens = TokenRegistry.load();
        for (String canonical : List.of("数量差", "单位换算差", "批次差", "时点差", "串换", "不可判定")) {
            assertFalse(tokens.diffLabel(canonical).isBlank(), "缺规范口径标签：" + canonical);
            assertFalse(tokens.diffShortLabel(canonical).isBlank(), "缺终端短标签：" + canonical);
            assertTrue(tokens.diffColorKey(canonical).startsWith("color."), "语义色令牌键不对：" + canonical);
            assertFalse(tokens.get(tokens.diffColorKey(canonical)).isBlank(), "语义色令牌为空：" + canonical);
        }
        assertEquals("[ok]", tokens.get("status.ok"));
        assertEquals("[warn]", tokens.get("status.warn"));
        assertEquals("[fail]", tokens.get("status.fail"));
        assertThrows(TokenException.class, () -> tokens.diffSlug("没登记过的口径"));
    }

    @Test
    void 关色时不出转义序列开色时只用令牌里的序列() {
        TokenRegistry tokens = TokenRegistry.load();
        ConsoleStyle plain = ConsoleStyle.create(tokens, false);
        ConsoleStyle colored = ConsoleStyle.create(tokens, true);

        assertEquals("[ok]", plain.marker("ok"), "关色时应直出文字");
        assertTrue(colored.marker("ok").startsWith(tokens.get("color.ok")), "开色应套用令牌里的语义色");
        assertTrue(colored.marker("ok").endsWith(tokens.get("color.reset")), "开色应套用令牌里的复位符");
        assertTrue(colored.diffLabel("数量差").contains("数量差"), "差异标签文字本身不应被改写");
        assertFalse(plain.diffLabel("数量差").contains("\u001B["), "关色时不应出现转义序列");
    }

    @Test
    void 渲染源码里没有裸ANSI转义序列() throws IOException {
        Path src = HOME.resolve("src/main/java");
        assertTrue(Files.isDirectory(src), "源码目录应存在：" + src);
        try (Stream<Path> files = Files.walk(src)) {
            List<Path> offenders = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> {
                        try {
                            String text = Files.readString(p, StandardCharsets.UTF_8);
                            return text.contains("\u001B[") || text.contains("\\033")
                                    || text.contains("\\" + "u001B") || text.contains("\\x1b");
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .toList();
            assertTrue(offenders.isEmpty(),
                    "渲染源码里出现裸 ANSI 转义序列（应改走 tokens.properties）：" + offenders);
        }
    }
}
