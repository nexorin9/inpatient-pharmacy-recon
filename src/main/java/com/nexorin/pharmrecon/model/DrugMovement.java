package com.nexorin.pharmrecon.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 统一内部模型：三路取数（HIS 只读视图 / 药库台账 xlsx / 供应商结算单 csv）
 * 必须产出同一结构，下游实体归并与规则判定只认这一个模型。
 *
 * <p>字段口径见 spec.md §2；本记录不含来源原文片段——原文片段按行号留在
 * {@code SourceReadResult.rawLines}，避免把「来源原始文本」混进跨源比对结构。
 */
public record DrugMovement(
        /** 来源标识：his-pharmacy / pharmacy-ledger / vendor-settlement */
        String source,
        /** 来源文件行号（xlsx 记 Excel 行号；csv 记物理行号；JDBC 记结果集行序） */
        int sourceRowNo,
        /** 出库流水号 / 库存行号 / 结算单号 */
        String sourceDocNo,
        /** 原始药名（自由文本，含规格与包装尾缀） */
        String drugTextRaw,
        /** 院内 HIS 药品编码 */
        String drugCodeHis,
        /** 医保 23 位药品码 */
        String drugCodeNhsa,
        /** 规格原文 */
        String specText,
        /** 数量（源单位） */
        BigDecimal quantity,
        /** 计量单位（盒/支/袋/瓶/片/粒） */
        String unitText,
        /** 批号 */
        String batchNo,
        /** 业务事件：dispense / return / stock / settlement */
        String eventType,
        /** 业务时间 */
        LocalDateTime eventTime,
        /** 金额（供应商结算单侧） */
        BigDecimal amount,
        /** 患者标识：只允许 HMAC-SHA256 序号，不落可识别明细 */
        String patientSeq) {
}
