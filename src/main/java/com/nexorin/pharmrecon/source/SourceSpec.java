package com.nexorin.pharmrecon.source;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 来源声明（声明式 spec）。三份来源（HIS 只读视图 / 药库台账 / 供应商结算单）
 * 用同一份结构描述：连接方式、凭据环境变量名、列角色映射、增量键、包装换算基准、字符集。
 *
 * <p>凭据只写<b>环境变量名</b>，不落任何口令明文。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SourceSpec {

    /** 来源标识（与命令 --source 的取值一致） */
    public String name;
    /** 中文名（终端展示用） */
    public String displayName;
    /** 事件类型：dispense / return / stock / settlement */
    public String eventType;
    /** 增量键：state 水位用 */
    public String incrementalKey;
    /** 连接方式 */
    public Connection connection = new Connection();
    /** 列角色映射：角色 → 来源列名（只认角色，不认列序） */
    public Map<String, String> columns = new LinkedHashMap<>();
    /** 包装换算基准 */
    public UnitConversions unitConversions = new UnitConversions();
    /** 凭据环境变量名：用途 → 环境变量名 */
    public Map<String, String> credentialEnv = new LinkedHashMap<>();

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Connection {
        /** jdbc / xlsx / csv */
        public String type;
        /** 文件投递形态的文件名（相对投递目录） */
        public String file;
        /** 字符集（如 GB18030 / UTF-8） */
        public String charset;
        /** csv 分隔符 */
        public String delimiter;
        /** csv 引号符 */
        public String quote;
        /** 表头占几行（xlsx 多表头用） */
        public Integer headerRows;
        /** xlsx 工作表名 */
        public String sheet;
        /** 投递目录里找不到时的回退目录（样例目录） */
        public String fallbackDir;
        /** JDBC：连接串环境变量名 */
        public String urlEnv;
        /** JDBC：用户名环境变量名 */
        public String userEnv;
        /** JDBC：口令环境变量名 */
        public String passwordEnv;
        /** JDBC：驱动类名环境变量名 */
        public String driverClassNameEnv;
        /** JDBC：只读视图查询 */
        public String query;
        /** JDBC：只读硬约束 */
        public Boolean readOnly;
        /** JDBC：连接超时（毫秒） */
        public Integer connectTimeoutMs;
        /** JDBC：socket 超时（毫秒） */
        public Integer socketTimeoutMs;
        /** JDBC：SSL 模式 */
        public String sslMode;
    }

    /** 包装换算基准：默认表 + 按药品编码的表 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UnitConversions {
        /** 单位 → 最小计量单位与换算比 */
        @JsonProperty("default")
        public Map<String, UnitConversion> defaults = new LinkedHashMap<>();
        /** 药品编码 → 单位 → 最小计量单位与换算比 */
        @JsonProperty("by_drug")
        public Map<String, Map<String, UnitConversion>> byDrug = new LinkedHashMap<>();
    }

    /** 单条换算：源单位 → 最小计量单位，换算比 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class UnitConversion {
        /** 最小计量单位 */
        public String base;
        /** 换算比（1 源单位 = ratio 最小计量单位） */
        public BigDecimal ratio = BigDecimal.ONE;
    }
}
