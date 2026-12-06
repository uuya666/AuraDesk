package com.example.csagent.auth.sms;

/**
 * 短信通道：真正对接运营商 / 云厂商时只换实现，业务层不用改。
 */
public interface SmsSender {

    /**
     * 把验证码发到手机号。
     *
     * @param phone 已校验过的大陆手机号
     * @param code  明文验证码
     * @param scene 业务场景，模板可按场景区分
     */
    void send(String phone, String code, SmsScene scene);
}
