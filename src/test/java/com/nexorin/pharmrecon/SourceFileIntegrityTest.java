package com.nexorin.pharmrecon;

import com.nexorin.pharmrecon.adapter.SourceReadResult;
import com.nexorin.pharmrecon.adapter.csv.CsvSettlementSource;
import com.nexorin.pharmrecon.adapter.xlsx.XlsxLedgerSource;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import com.nexorin.pharmrecon.util.Ids;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 取数不得改写来源文件：药库系统导出的台账与供应商结算单是原件，
 * 读一次就变字节会让「同一业务日期重跑导出包逐字节相同」永远做不到。
 */
class SourceFileIntegrityTest {

    private static final Path HOME = Paths.get("").toAbsolutePath().normalize();

    @Test
    void 读台账不改动源文件字节() throws Exception {
        Path file = HOME.resolve("tests/samples/pharmacy-ledger.xlsx");
        String before = sha256(file);
        SourceSpec spec = SourceSpecLoader.load(HOME.resolve("sources/pharmacy-ledger.json"));
        SourceReadResult result = new XlsxLedgerSource(spec, file).read();
        assertEquals(7, result.movements.size());
        assertEquals(before, sha256(file), "读台账不能改写源文件");
    }

    @Test
    void 读结算单不改动源文件字节() throws Exception {
        Path file = HOME.resolve("tests/samples/vendor-settlement.csv");
        String before = sha256(file);
        SourceSpec spec = SourceSpecLoader.load(HOME.resolve("sources/vendor-settlement.json"));
        SourceReadResult result = new CsvSettlementSource(spec, file).read();
        assertEquals(7, result.movements.size());
        assertEquals(before, sha256(file), "读结算单不能改写源文件");
    }

    private static String sha256(Path file) throws Exception {
        return Ids.sha256(new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1));
    }
}
