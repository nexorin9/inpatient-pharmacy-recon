package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecException;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 来源声明：缺必填项必须点名，不猜、不用默认值掩盖。 */
class SourceSpecLoaderTest {

    private static final Path HOME = Paths.get("").toAbsolutePath().normalize();

    @Test
    void 三份声明都能加载且列角色齐全() {
        SourceSpec vendor = SourceSpecLoader.load(HOME.resolve("sources/vendor-settlement.json"));
        assertEquals("vendor-settlement", vendor.name);
        assertEquals("csv", vendor.connection.type);
        assertEquals("GB18030", vendor.connection.charset);
        assertTrue(vendor.columns.containsKey("drug_text"));
        assertTrue(vendor.columns.containsKey("quantity"));
        assertTrue(vendor.columns.containsKey("unit"));

        SourceSpec ledger = SourceSpecLoader.load(HOME.resolve("sources/pharmacy-ledger.json"));
        assertEquals("xlsx", ledger.connection.type);
        assertEquals(2, ledger.connection.headerRows);

        SourceSpec his = SourceSpecLoader.load(HOME.resolve("sources/his-pharmacy.json"));
        assertEquals("jdbc", his.connection.type);
        assertEquals("HIS_DB_PASSWORD", his.credentialEnv.get("password"));
    }

    @Test
    void 缺列角色时报错并点名缺哪一列() throws Exception {
        Path dir = Files.createTempDirectory("pharm-recon-spec");
        Path file = dir.resolve("broken.json");
        Files.writeString(file, """
                {
                  "name": "broken",
                  "connection": { "type": "csv", "file": "x.csv" },
                  "columns": { "drug_text": "药品名称" }
                }
                """, java.nio.charset.StandardCharsets.UTF_8);
        SourceSpecException e = assertThrows(SourceSpecException.class, () -> SourceSpecLoader.load(file));
        assertEquals("config_error", e.failureClass());
        assertTrue(e.getMessage().contains("quantity"), "报错必须点名缺失的列角色：" + e.getMessage());
    }

    @Test
    void 缺name时报错并点名() throws Exception {
        Path dir = Files.createTempDirectory("pharm-recon-spec2");
        Path file = dir.resolve("broken2.json");
        Files.writeString(file, """
                {
                  "connection": { "type": "csv", "file": "x.csv" },
                  "columns": { "drug_text": "药品名称", "quantity": "数量", "unit": "单位" }
                }
                """, java.nio.charset.StandardCharsets.UTF_8);
        SourceSpecException e = assertThrows(SourceSpecException.class, () -> SourceSpecLoader.load(file));
        assertTrue(e.getMessage().contains("name"));
    }

    @Test
    void 来源文件找不到时报config_error并点名文件() {
        SourceSpec spec = SourceSpecLoader.load(HOME.resolve("sources/vendor-settlement.json"));
        spec.connection.fallbackDir = null;
        spec.connection.file = "not-exist-settlement.csv";
        Path missing = HOME.resolve("no-such-dir");
        SourceSpecException e = assertThrows(SourceSpecException.class,
                () -> SourceSpecLoader.resolveFile(spec, missing, HOME));
        assertEquals("config_error", e.failureClass());
        assertTrue(e.getMessage().contains("not-exist-settlement.csv"));
    }
}
