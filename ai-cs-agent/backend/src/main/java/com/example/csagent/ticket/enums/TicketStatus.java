package com.example.csagent.ticket.enums;

import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;

import java.util.List;
import java.util.Map;

/**
 * 工单状态机：允许的流转集中在一张表里，非法流转抛 409。
 */
public enum TicketStatus {

    PENDING("待处理"),
    PROCESSING("处理中"),
    RESOLVED("已解决"),
    CLOSED("已关闭");

    /** 每个状态允许流转到的下一批状态 */
    private static final Map<TicketStatus, List<TicketStatus>> TRANSITIONS = Map.of(
            PENDING, List.of(PROCESSING, CLOSED),
            PROCESSING, List.of(PENDING, RESOLVED, CLOSED),
            RESOLVED, List.of(PROCESSING, CLOSED),
            CLOSED, List.of()
    );

    private final String label;

    TicketStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static TicketStatus of(String code) {
        try {
            return TicketStatus.valueOf(code.trim().toUpperCase());
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的工单状态: " + code);
        }
    }

    /** 校验流转是否合法，不合法抛 409 */
    public void checkTransitTo(TicketStatus target) {
        if (this == target) {
            throw new BizException(ErrorCode.CONFLICT, "工单已经是「" + target.label + "」状态");
        }
        if (!TRANSITIONS.get(this).contains(target)) {
            throw new BizException(ErrorCode.CONFLICT,
                    "不允许从「" + this.label + "」流转到「" + target.label + "」");
        }
    }

    public boolean isClosed() {
        return this == CLOSED;
    }
}
