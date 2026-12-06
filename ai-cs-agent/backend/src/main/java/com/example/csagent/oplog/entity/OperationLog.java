package com.example.csagent.oplog.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作日志行，对应 operation_log（建表脚本 sql/14-operation-log.sql）。
 *
 * <p>operator_* 是登录账号快照；module / action 存字典编码。
 */
@Data
@TableName("operation_log")
public class OperationLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 操作人 ID（customer.id），无会话时为空 */
    private Long operatorId;

    /** 操作人姓名快照，避免改名后历史日志失真 */
    private String operatorName;

    /** 操作人等级快照（NORMAL / VIP） */
    private String operatorLevel;

    /** 模块编码：TICKET / CUSTOMER / STAFF / KNOWLEDGE / FEEDBACK */
    private String module;

    /** 动作编码：CREATE / UPDATE / DELETE / ASSIGN / STATUS / HANDLE */
    private String action;

    /** 请求参数摘要（JSON，已截断） */
    private String detail;

    private String uri;

    private String httpMethod;

    private String ip;

    private String userAgent;

    /** 1 成功 / 0 失败 */
    private Integer success;

    private String errorMsg;

    /** 耗时（毫秒） */
    private Integer costMs;

    private LocalDateTime createdAt;
}
