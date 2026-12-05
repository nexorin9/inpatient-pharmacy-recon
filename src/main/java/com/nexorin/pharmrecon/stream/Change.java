package com.nexorin.pharmrecon.stream;

/**
 * 映射链的一级变更：从哪一列到哪一内部字段、为何变更。
 * 逐级 fold 后形成一条可回指的 Change 链——给内部字段能反查回来源列名。
 */
public record Change(
        String stage,
        String sourceColumn,
        String targetField,
        String reason) {

    @Override
    public String toString() {
        return stage + ": " + sourceColumn + " → " + targetField + "（" + reason + "）";
    }
}
