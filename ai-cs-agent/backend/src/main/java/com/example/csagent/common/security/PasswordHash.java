package com.example.csagent.common.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * 口令散列：{@code salt$sha256(salt + 明文)}。
 *
 * <p>演示项目不引第三方加密库，用 JDK 自带的 SHA-256 加随机盐即可满足「库里不存明文」。
 * 生产环境请换成 BCrypt / Argon2（自带工作因子，抗暴力破解）。
 */
public final class PasswordHash {

    /** 盐长度（字节），16 字节 = 32 位十六进制 */
    private static final int SALT_BYTES = 16;

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final HexFormat HEX = HexFormat.of();

    private PasswordHash() {
    }

    /** 生成新口令的存储串，每次调用盐都不同 */
    public static String encode(String raw) {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        String saltHex = HEX.formatHex(salt);
        return saltHex + "$" + digest(saltHex, raw);
    }

    /**
     * 校验明文与库里的存储串是否匹配。
     * 存储串为空（历史数据 / 被清空）时一律不通过，避免空密码登录。
     */
    public static boolean matches(String raw, String stored) {
        if (raw == null || stored == null) {
            return false;
        }
        int split = stored.indexOf('$');
        if (split <= 0 || split == stored.length() - 1) {
            return false;
        }
        String saltHex = stored.substring(0, split);
        return MessageDigest.isEqual(
                digest(saltHex, raw).getBytes(StandardCharsets.UTF_8),
                stored.substring(split + 1).getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(String saltHex, String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(saltHex.getBytes(StandardCharsets.UTF_8));
            md.update(raw.getBytes(StandardCharsets.UTF_8));
            return HEX.formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", e);
        }
    }
}
