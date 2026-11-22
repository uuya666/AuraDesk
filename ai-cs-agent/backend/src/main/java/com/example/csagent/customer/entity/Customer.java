package com.example.csagent.customer.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户（同时是登录账号：手机号 + 口令）
 */
@Data
@TableName("customer")
public class Customer {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** 手机号：既是联系方式也是登录账号，全表唯一 */
    private String phone;

    /**
     * 登录账号（选填）：与手机号二选一登录。
     * 字母开头 4~20 位字母/数字/下划线；为空表示只能用手机号登录。
     */
    private String account;

    /** 头像 URL（OSS 直链或本地 /uploads/...）；为空时前端用姓氏首字当默认头像 */
    private String avatar;

    /** NORMAL 普通 / VIP 会员 */
    private String level;

    private String remark;

    /** 1 启用 / 0 停用：停用只是档案标记，历史订单、会话、工单照常可查 */
    private Integer enabled;

    /**
     * 口令散列（{@code salt$sha256}）。
     * 任何接口都不外发，直接忽略序列化——用户列表、详情都不会带出这个字段。
     */
    @JsonIgnore
    private String password;

    /** 最近一次登录时间，登录成功后回写 */
    private LocalDateTime lastLoginAt;

    private LocalDateTime createdAt;
}
