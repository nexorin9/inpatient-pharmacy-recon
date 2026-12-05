package com.nexorin.pharmrecon.report;

import java.nio.file.Path;
import java.util.List;

/**
 * 导出包契约（id10）：out/&lt;业务日期&gt;/ 四件套文件名、列顺序、编码（UTF-8 with BOM）、manifest 版本。
 * 主体四件套的幂等性不受附加件影响。
 */
public final class ExportBundle {

    public static final String DIFF_TABLE = "diff-table.csv";
    public static final String UNMATCHED_MANUAL = "unmatched-manual.csv";
    public static final String MANIFEST = "manifest.json";
    public static final String NOTE = "差异说明.md";
    /** 附加件（第四件套之外，不影响主体幂等性） */
    public static final String PRINT_VIEW = "打印视图.md";
    public static final String COVER = "封面.md";
    public static final String CATALOG_SNAPSHOT = "catalog-snapshot.json";

    public static final List<String> CORE_FOUR = List.of(
            DIFF_TABLE, UNMATCHED_MANUAL, MANIFEST, NOTE);

    /** 非确定性字段清单：只 manifest 可变，主体 csv 不含 */
    public static final List<String> NON_DETERMINISTIC_FIELDS = List.of(
            "run_id", "generated_at", "watermark_at", "confirmed_at", "replay_of");

    private ExportBundle() {
    }

    public static Path dir(Path outRoot, String businessDate) {
        return outRoot.resolve(businessDate);
    }
}
