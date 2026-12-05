package com.nexorin.pharmrecon.stream;

import com.nexorin.pharmrecon.model.DrugMovement;

import java.util.Map;

/**
 * 消息流四型：Record / State / Log / Trace。
 * 对照参考实现 airbyte-cdk 的 AirbyteMessage：异常时先发一条 Trace 再决定是否继续，
 * 而不是直接抛异常中断整条流。
 */
public sealed interface Message {

    /** 一条归一后的业务记录 */
    record Record(String source, int rowNo, DrugMovement data) implements Message {
    }

    /** 增量水位：来源 → 水位值 */
    record State(String source, String watermark) implements Message {
    }

    /** 非异常说明（合计行跳过、脏行列定位） */
    record Log(String source, String level, String message) implements Message {
    }

    /** 失败轨迹：携带失败分类与错误码，先发后决策 */
    record Trace(String source, FailureClass failureClass, String code, String message, int rowNo) implements Message {
    }

    /** 失败分类常量：全局五类，日志与 manifest 统一使用 */
    enum FailureClass {
        config_error, transient_error, permission_denied, decode_error, schema_mismatch;

        public static FailureClass parse(String raw) {
            if (raw == null) {
                return config_error;
            }
            for (FailureClass c : values()) {
                if (c.name().equalsIgnoreCase(raw.trim())) {
                    return c;
                }
            }
            return config_error;
        }
    }

    /** 来源状态三档 */
    enum SourceStatus {
        ok, warn, fail
    }

    /** 便捷工厂：把一条 Trace 消息包成单元素 map，供 manifest 计数 */
    static Map<String, Object> traceToMap(Trace trace) {
        return Map.of(
                "source", trace.source(),
                "failure_class", trace.failureClass().name(),
                "code", trace.code(),
                "message", trace.message(),
                "row_no", trace.rowNo());
    }
}
