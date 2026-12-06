package com.example.csagent.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单
 */
@Data
@TableName("ticket")
public class Ticket {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String ticketNo;

    private String conversationId;

    private Long customerId;

    private String customerName;

    private String title;

    private String content;

    /** ORDER / LOGISTICS / REFUND / PRODUCT / OTHER */
    private String category;

    /** LOW / MEDIUM / HIGH / URGENT */
    private String priority;

    /** PENDING / PROCESSING / RESOLVED / CLOSED */
    private String status;

    private String aiSummary;

    /** 处理人姓名快照，展示为「客服-小林」；手工填写的老数据只有这一列 */
    private String assignee;

    /** 处理人客服账户 ID（cs_staff.id），未指派或手工填写时为空 */
    private Long assigneeId;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime closedAt;
}
