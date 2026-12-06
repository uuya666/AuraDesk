package com.example.csagent.auth.vo;

/**
 * 登录验证码出参。
 *
 * @param imageBase64 PNG 的 Base64（不含 data: 前缀），前端拼成 img src
 * @param ttlSeconds  有效秒数，过期需刷新
 */
public record CaptchaVO(String imageBase64, int ttlSeconds) {
}
