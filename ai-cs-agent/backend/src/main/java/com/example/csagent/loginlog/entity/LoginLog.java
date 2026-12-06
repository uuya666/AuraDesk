package com.example.csagent.loginlog.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 登录日志行，对应 login_log（建表脚本 sql/16-login-log.sql）。
 *
 * <p>account 是「输入值」，customer_* 是匹配到的用户快照；
 * action / reason_code 存字典编码，中文见 Dicts.LOGIN_ACTION / Dicts.LOGIN_FAIL_REASON。
 */
@Data
@TableName("login_log")
public class LoginLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录时输入的账号或手机号（原样记录，失败也记） */
    private String account;

    /** 匹配到的用户 ID（customer.id），查无此人时为空 */
    private Long customerId;

    /** 姓名快照 */
    private String customerName;

    /** 等级快照（NORMAL / VIP） */
    private String customerLevel;

    /** 登录方式：PHONE / ACCOUNT / AUTO */
    private String loginType;

    /** LOGIN 登录 / LOGOUT 退出 */
    private String action;

    /** 1 成功 / 0 失败 */
    private Integer success;

    /** 失败分类：CAPTCHA / CREDENTIALS / LOCKED / DISABLED / BAD_REQUEST */
    private String reasonCode;

    /** 失败原因原文 */
    private String reason;

    /** 来源 IP（优先 X-Forwarded-For 首段） */
    private String ip;

    private String userAgent;

    /** 耗时（毫秒），含验证码校验与口令比对 */
    private Integer costMs;

    private LocalDateTime createdAt;
}
