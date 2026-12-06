package com.example.csagent.staff.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客服账户：工单指派与工作台身份的来源。
 *
 * <p>只做「谁在处理」这件事，不参与登录（登录仍是 customer 表）。
 * 工单里的 assignee 是姓名快照，assignee_id 指向这里，客服停用后历史工单不受影响。
 */
@Data
@TableName("cs_staff")
public class CsStaff {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 工号，形如 CS-1001，新增时留空由后端生成 */
    private String staffNo;

    /** 姓名，下拉展示为「客服-小林」 */
    private String name;

    private String phone;

    /** AGENT 客服 / LEAD 组长 */
    private String role;

    /** 1 在岗 / 0 停用 */
    private Integer enabled;

    /** 1 系统内置账户：不可停用、不可删除，用于兜底的管理员 */
    private Integer builtIn;

    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
