package com.nexorin.pharmrecon.adapter;

import com.nexorin.pharmrecon.model.DrugMovement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次来源读取的结果：归一后的流水 + 定位到行号的脏行 + 原文片段。
 * 原文片段按行号另存，避免污染跨源比对的内部模型。
 */
public class SourceReadResult {

    /** 来源标识 */
    public final String source;
    /** 归一后的流水 */
    public final List<DrugMovement> movements = new ArrayList<>();
    /** 脏行/缺列/不可解析行：定位到行号，不静默丢 */
    public final List<RowProblem> problems = new ArrayList<>();
    /** 非异常的说明（如合计行已跳过） */
    public final List<String> logs = new ArrayList<>();
    /** 行号 → 来源原文片段 */
    public final Map<Integer, String> rawLines = new LinkedHashMap<>();
    /** 读到的物理行数 */
    public int rowsRead;

    public SourceReadResult(String source) {
        this.source = source;
    }

    /** 一条被定位到行号的问题 */
    public static class RowProblem {
        /** 来源行号 */
        public final int rowNo;
        /** 为什么这条没进流水 */
        public final String reason;
        /** 来源原文片段（脱敏前只在本地内存里，不落导出包） */
        public final String quote;

        public RowProblem(int rowNo, String reason, String quote) {
            this.rowNo = rowNo;
            this.reason = reason;
            this.quote = quote;
        }

        @Override
        public String toString() {
            return "第 " + rowNo + " 行：" + reason;
        }
    }
}
