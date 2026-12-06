package com.example.csagent.auth.vo;

/**
 * 发送短信验证码后的回执。
 *
 * @param expireSeconds     验证码有效秒数
 * @param resendAfterSeconds 多久后可再次发送
 * @param debugCode         仅开发模式（expose-code=true）回传明文，方便联调；生产应为 null
 */
public record SmsSendVO(int expireSeconds, int resendAfterSeconds, String debugCode) {
}
