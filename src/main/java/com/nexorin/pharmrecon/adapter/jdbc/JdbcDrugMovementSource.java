package com.nexorin.pharmrecon.adapter.jdbc;

import com.nexorin.pharmrecon.adapter.Source;
import com.nexorin.pharmrecon.model.DrugMovement;
import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.stream.Message;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * JDBC 只读视图适配器（id26）：驱动运行时反射注册、只读查询、结果集按列角色映射为 DrugMovement。
 * 四类失败分类：连不上→config_error（点名驱动类名）、无 SELECT 权限→permission_denied、
 * 列改名→schema_mismatch（点名缺列）、超时→transient_error。
 * 只读硬约束：产品代码不提供任何 DML 路径，非只读账号拒绝连接。
 */
public final class JdbcDrugMovementSource implements Source {

    private final SourceSpec spec;
    private final String url;
    private final String user;
    private final String password;
    private final String driverClass;

    public JdbcDrugMovementSource(SourceSpec spec, String url, String user, String password, String driverClass) {
        this.spec = spec;
        this.url = url;
        this.user = user;
        this.password = password;
        this.driverClass = driverClass;
    }

    @Override
    public SourceSpec spec() {
        return spec;
    }

    @Override
    public CheckResult check() {
        if (driverClass == null || driverClass.isBlank()) {
            return new CheckResult(Message.SourceStatus.fail, Message.FailureClass.config_error,
                    "缺少 JDBC 驱动类名（环境变量 " + safe(spec.connection.driverClassNameEnv) + "）");
        }
        if (!loadDriver()) {
            return new CheckResult(Message.SourceStatus.fail, Message.FailureClass.config_error,
                    "JDBC 驱动类 " + driverClass + " 加载失败（驱动不入包，需医院提供并放到 classpath）");
        }
        if (url == null || url.isBlank()) {
            return new CheckResult(Message.SourceStatus.fail, Message.FailureClass.config_error,
                    "缺少 JDBC 连接串（环境变量 " + safe(spec.connection.urlEnv) + "）");
        }
        if (!Boolean.TRUE.equals(spec.connection.readOnly)) {
            return new CheckResult(Message.SourceStatus.fail, Message.FailureClass.permission_denied,
                    "来源声明未标记 read_only，拒绝以非只读账号连接");
        }
        try (Connection c = connect()) {
            return new CheckResult(Message.SourceStatus.ok, null, "连接可达");
        } catch (SQLException e) {
            return new CheckResult(Message.SourceStatus.fail, classify(e), "连接失败：" + e.getMessage());
        }
    }

    @Override
    public List<Message> read() {
        List<Message> out = new ArrayList<>();
        CheckResult chk = check();
        if (!chk.ok()) {
            out.add(new Message.Trace(spec.name, chk.failureClass(), chk.failureClass().name(),
                    chk.reason(), 0));
            return out;
        }
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(spec.connection.query)) {
            ps.setObject(1, LocalDate.now().toString());
            try (ResultSet rs = ps.executeQuery()) {
                int row = 0;
                while (rs.next()) {
                    row++;
                    try {
                        out.add(new Message.Record(spec.name, row, mapRow(rs, row)));
                    } catch (SQLException e) {
                        out.add(new Message.Trace(spec.name, Message.FailureClass.schema_mismatch,
                                "schema_mismatch", "列改名或缺列：" + e.getMessage(), row));
                    }
                }
                out.add(new Message.State(spec.name, spec.incrementalKey + "@" + row));
            }
        } catch (SQLException e) {
            out.add(new Message.Trace(spec.name, classify(e), classify(e).name(),
                    "查询失败：" + e.getMessage(), 0));
        }
        return out;
    }

    /** 结果集按列角色映射：列名取自声明的 columns（角色 → 来源列名） */
    DrugMovement mapRow(ResultSet rs, int rowNo) throws SQLException {
        String colDoc = col("doc_no");
        String colCode = col("drug_code");
        String colText = col("drug_text");
        String colSpec = col("spec_text");
        String colUnit = col("unit");
        String colBatch = col("batch_no");
        String colQty = col("quantity");
        String colEvent = col("event_type");
        String colTime = col("event_time");

        String docNo = getString(rs, colDoc);
        String code = getString(rs, colCode);
        String text = getString(rs, colText);
        String unit = getString(rs, colUnit);
        String qtyRaw = getString(rs, colQty);
        BigDecimal qty = null;
        if (qtyRaw != null && !qtyRaw.isBlank()) {
            qty = new BigDecimal(qtyRaw.replace(",", "").trim());
        }
        String event = getString(rs, colEvent);
        String timeRaw = getString(rs, colTime);
        LocalDateTime eventTime = null;
        if (timeRaw != null && !timeRaw.isBlank()) {
            try {
                eventTime = LocalDateTime.parse(timeRaw.trim().replace(' ', 'T'));
            } catch (Exception ignored) {
                try {
                    eventTime = LocalDate.parse(timeRaw.trim().substring(0, 10)).atStartOfDay();
                } catch (Exception ignored2) {
                    eventTime = null;
                }
            }
        }
        return new DrugMovement(spec.name, rowNo, docNo, text, code, null,
                getString(rs, colSpec), qty, unit, getString(rs, colBatch),
                event == null ? "dispense" : event.toLowerCase(Locale.ROOT), eventTime,
                null, null);
    }

    private String col(String role) {
        String c = spec.columns.get(role);
        return c == null ? role : c;
    }

    private static String getString(ResultSet rs, String column) throws SQLException {
        if (column == null || column.isBlank()) {
            return null;
        }
        String v = rs.getString(column);
        return v == null || v.isBlank() ? null : v;
    }

    private boolean loadDriver() {
        try {
            Class.forName(driverClass);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    /** 失败分类：连不上→config_error / 无权限→permission_denied / 列改名→schema_mismatch / 超时→transient_error */
    static Message.FailureClass classify(SQLException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        int code = e.getErrorCode();
        if (msg.contains("permission denied") || msg.contains("ora-01031") || code == 1044 || code == 1045) {
            return Message.FailureClass.permission_denied;
        }
        if (msg.contains("column") || msg.contains("ora-00904") || msg.contains("unknown column")) {
            return Message.FailureClass.schema_mismatch;
        }
        if (msg.contains("timeout") || msg.contains("timed out") || code == 1013) {
            return Message.FailureClass.transient_error;
        }
        return Message.FailureClass.config_error;
    }

    private static String safe(String s) {
        return s == null ? "（未声明）" : s;
    }
}
