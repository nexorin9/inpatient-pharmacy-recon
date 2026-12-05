package com.nexorin.pharmrecon.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.nexorin.pharmrecon.adapter.csv.CsvSettlementSource;
import com.nexorin.pharmrecon.source.Catalog;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.source.SourceSpecLoader;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * catalog 子命令（id32）：discover（从样本反推列名与推断类型）+ 与声明合成，
 * 列名对不上报 schema_mismatch 并点名缺列；快照落 out/<业务日期>/catalog-snapshot.json。
 */
@Command(name = "catalog", description = "从样本反推字段目录并与来源声明合成")
public class CatalogCommand implements Callable<Integer> {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @Option(names = "--date", required = true, description = "业务日期")
    String businessDate;

    @Option(names = "--home", defaultValue = ".", description = "项目根目录")
    String home;

    @Option(names = "--spec-dir", defaultValue = "sources", description = "来源声明目录")
    String specDir;

    @Option(names = "--input-dir", defaultValue = "inbox", description = "投递目录")
    String inputDir;

    @Option(names = "--out-dir", defaultValue = "out", description = "导出目录")
    String outDir;

    @Override
    public Integer call() {
        Path homePath = Paths.get(home).toAbsolutePath().normalize();
        List<SourceSpec> specs = SourceSpecLoader.loadAll(homePath.resolve(specDir));
        Map<String, Object> snapshots = new LinkedHashMap<>();
        for (SourceSpec spec : specs) {
            String type = spec.connection.type.toLowerCase(Locale.ROOT);
            if ("jdbc".equals(type)) {
                snapshots.put(spec.name, note("jdbc 来源无样本文件，按声明合成", spec));
                continue;
            }
            Path file;
            try {
                file = SourceSpecLoader.resolveFile(spec, homePath.resolve(inputDir), homePath);
            } catch (Exception e) {
                snapshots.put(spec.name, note("样本文件不存在，按声明合成", spec));
                continue;
            }
            try {
                List<String> headers = readHeaders(file, type, spec);
                List<Map<String, String>> rows = new ArrayList<>();
                Catalog discovered = Catalog.discover(headers, rows);
                discovered.requireRoles(spec);
                Catalog.Synthesis synthesis = discovered.synthesize(spec);
                List<Map<String, Object>> cols = new ArrayList<>();
                for (Catalog.Column c : synthesis.catalog().columns()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("column", c.name());
                    m.put("role", c.role());
                    m.put("internal_field", c.internalField());
                    m.put("inferred_type", c.inferredType());
                    cols.add(m);
                }
                Map<String, Object> snap = new LinkedHashMap<>();
                snap.put("columns", cols);
                snap.put("conflicts", synthesis.conflicts());
                snapshots.put(spec.name, snap);
                System.out.println("[ok] " + spec.name + "：反推 " + headers.size() + " 列，冲突 "
                        + synthesis.conflicts().size() + " 处");
            } catch (Catalog.CatalogException e) {
                System.err.println("[fail] schema_mismatch " + spec.name + "：" + e.getMessage());
                return 2;
            } catch (Exception e) {
                System.err.println("[fail] decode_error " + spec.name + "：" + e.getMessage());
                return 2;
            }
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("business_date", businessDate);
        root.put("sources", snapshots);
        try {
            Path dir = homePath.resolve(outDir).resolve(businessDate);
            Files.createDirectories(dir);
            MAPPER.writeValue(dir.resolve("catalog-snapshot.json").toFile(), root);
            System.out.println("目录快照：" + homePath.relativize(dir.resolve("catalog-snapshot.json")));
        } catch (Exception e) {
            System.err.println("[fail] 快照落盘失败：" + e.getMessage());
            return 2;
        }
        return 0;
    }

    private List<String> readHeaders(Path file, String type, SourceSpec spec) throws Exception {
        if ("csv".equals(type)) {
            String charset = spec.connection.charset == null ? "UTF-8" : spec.connection.charset;
            String first = Files.readAllLines(file, java.nio.charset.Charset.forName(charset)).get(0);
            return splitCsv(first, spec.connection.delimiter == null ? "," : spec.connection.delimiter);
        }
        // xlsx：用 POI 读第一行（多表头时第一行可能是分组表头，取声明 headerRows 的最后一行）
        try (var wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(file.toFile(), null, true)) {
            var sheet = spec.connection.sheet == null ? wb.getSheetAt(0) : wb.getSheet(spec.connection.sheet);
            int headerRow = Math.max(0, (spec.connection.headerRows == null ? 1 : spec.connection.headerRows) - 1);
            var row = sheet.getRow(headerRow);
            List<String> headers = new ArrayList<>();
            if (row != null) {
                for (int i = 0; i < row.getLastCellNum(); i++) {
                    var cell = row.getCell(i);
                    headers.add(cell == null ? "" : cell.toString().trim());
                }
            }
            return headers;
        }
    }

    private List<String> splitCsv(String line, String delimiter) {
        List<String> out = new ArrayList<>();
        for (String s : line.split(java.util.regex.Pattern.quote(delimiter))) {
            out.add(s.replace("\"", "").trim());
        }
        return out;
    }

    private Map<String, Object> note(String text, SourceSpec spec) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("note", text);
        m.put("declared_columns", spec.columns);
        return m;
    }
}
