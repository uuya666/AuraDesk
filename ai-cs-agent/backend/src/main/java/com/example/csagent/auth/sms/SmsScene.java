package com.example.csagent.auth.sms;

import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;

/**
 * 短信验证码使用场景：不同场景的码互不通用，避免「注册码拿去登录」。
 */
public enum SmsScene {
    /** 注册：手机号必须尚未注册 */
    REGISTER,
    /** 登录：手机号必须已存在（预留给短信登录 / 二次校验） */
    LOGIN;

    public static SmsScene from(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请指定验证码场景：REGISTER 或 LOGIN");
        }
        try {
            return SmsScene.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "验证码场景只能是 REGISTER 或 LOGIN");
        }
    }
}
