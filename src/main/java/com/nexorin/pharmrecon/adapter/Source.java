package com.nexorin.pharmrecon.adapter;

import com.nexorin.pharmrecon.source.SourceSpec;
import com.nexorin.pharmrecon.stream.Message;

import java.util.List;

/**
 * 三种取数形态的共同契约：每个来源实现同一接口，统一产出消息流（Record/Log/Trace/State），
 * 失败以带分类的 Trace 上报而不是抛异常中断整条命令。
 *
 * <p>对照参考实现 airbyte-cdk AirbyteConnectorRunnable.handleOperationException：
 * check 分支不抛异常，改为产出 errorTrace 与 connectionStatus。
 */
public interface Source {

    /** 来源声明 */
    SourceSpec spec();

    /** 连通体检：返回状态与原因，不抛异常 */
    CheckResult check();

    /** 读取：产出消息流 */
    List<Message> read();

    /** 体检结果 */
    record CheckResult(Message.SourceStatus status, Message.FailureClass failureClass, String reason) {
        public boolean ok() {
            return status == Message.SourceStatus.ok;
        }
    }
}
