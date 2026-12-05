package com.nexorin.pharmrecon.submit;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 回执状态机五态（id46）：PENDING_SUBMIT → SUBMITTING → ACKED / REJECTED / PARTIAL / REPLAYABLE。
 * 非法迁移被拦截（不从 CONFIRMED 直接跳 WRITTEN_BACK）；超时场景差异级停在 CONFIRMED。
 */
public final class SubmitStateMachine {

    public enum State {
        PENDING_SUBMIT, SUBMITTING, ACKED, REJECTED, PARTIAL, REPLAYABLE, CONFIRMED, WRITTEN_BACK
    }

    private static final Set<State> TERMINAL = EnumSet.of(
            State.ACKED, State.REJECTED, State.PARTIAL, State.REPLAYABLE);

    /** 合法迁移表 */
    private static boolean allowed(State from, State to) {
        return switch (from) {
            case PENDING_SUBMIT -> to == State.SUBMITTING;
            case SUBMITTING -> TERMINAL.contains(to);
            case CONFIRMED -> to == State.PENDING_SUBMIT;
            case REPLAYABLE -> to == State.SUBMITTING; // 同幂等键重投
            default -> false;
        };
    }

    /** 迁移，非法则抛错 */
    public State transition(State from, State to) {
        if (!allowed(from, to)) {
            throw new IllegalStateException("非法状态迁移：" + from + " → " + to + "（拦截，不写回）");
        }
        return to;
    }

    /** 差异级状态：产品最多推进到 CONFIRMED，不得越过闸门直接 WRITTEN_BACK */
    public State advanceDiffLevel(State current, boolean writeBackAcknowledged) {
        if (current == State.CONFIRMED && writeBackAcknowledged) {
            return State.WRITTEN_BACK;
        }
        if (current == State.CONFIRMED && !writeBackAcknowledged) {
            return State.CONFIRMED; // 超时/失败：停在 CONFIRMED，不误标 WRITTEN_BACK
        }
        if (current == State.ACKED) {
            return State.WRITTEN_BACK;
        }
        return current;
    }

    /** 失败分类映射：4xx→REJECTED，401/403→REJECTED，超时/5xx→REPLAYABLE */
    public State classifyFailure(int httpStatus, boolean timeout) {
        if (timeout || httpStatus >= 500 || httpStatus == 429) {
            return State.REPLAYABLE;
        }
        return State.REJECTED;
    }

    /** PARTIAL：accepted>0 且 rejected>0 */
    public State partialOrAck(int accepted, int rejected) {
        if (accepted > 0 && rejected > 0) {
            return State.PARTIAL;
        }
        return rejected > 0 ? State.REJECTED : State.ACKED;
    }

    /** 迁移轨迹 */
    public List<State> simulate(State... states) {
        List<State> trace = new ArrayList<>();
        State cur = states[0];
        trace.add(cur);
        for (int i = 1; i < states.length; i++) {
            cur = transition(cur, states[i]);
            trace.add(cur);
        }
        return trace;
    }
}
