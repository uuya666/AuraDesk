package com.example.csagent.auth.support;

import com.example.csagent.auth.vo.CaptchaVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

/**
 * 登录图形验证码：答案存在 HttpSession，图片以 Base64 PNG 返回给前端。
 *
 * <p>校验成功后立即消费（一次性）；过期、未取码、输错一律 400，
 * 且不计入口令失败次数（冷静期只管密码）。
 */
@Component
public class CaptchaSupport {

    public static final String SESSION_CODE = "CS_LOGIN_CAPTCHA_CODE";
    public static final String SESSION_EXPIRE = "CS_LOGIN_CAPTCHA_EXPIRE";

    /** 去掉易混字符 0/O、1/I/L */
    private static final char[] ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();

    private static final SecureRandom RANDOM = new SecureRandom();

    private final int length;
    private final int ttlSeconds;
    private final int width;
    private final int height;

    public CaptchaSupport(
            @Value("${app.auth.captcha.length:4}") int length,
            @Value("${app.auth.captcha.ttl-seconds:300}") int ttlSeconds,
            @Value("${app.auth.captcha.width:120}") int width,
            @Value("${app.auth.captcha.height:40}") int height) {
        if (length < 4 || length > 8) {
            throw new IllegalArgumentException("captcha.length 需在 4~8");
        }
        if (ttlSeconds < 30) {
            throw new IllegalArgumentException("captcha.ttl-seconds 至少 30 秒");
        }
        this.length = length;
        this.ttlSeconds = ttlSeconds;
        this.width = width;
        this.height = height;
    }

    /** 生成新验证码，覆盖会话里上一份（刷新即作废旧码） */
    public CaptchaVO refresh(HttpSession session) {
        String code = randomCode(length);
        session.setAttribute(SESSION_CODE, code);
        session.setAttribute(SESSION_EXPIRE, Instant.now().getEpochSecond() + ttlSeconds);
        return new CaptchaVO(toPngBase64(code), ttlSeconds);
    }

    /**
     * 校验并消费验证码。通过后清掉会话里的码，防止重放。
     *
     * @throws BizException 400 未取码 / 已过期 / 输入为空或不匹配
     */
    public void verifyAndConsume(HttpSession session, String input) {
        if (!StringUtils.hasText(input)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请输入验证码");
        }

        String expected = (String) session.getAttribute(SESSION_CODE);
        Long expireAt = (Long) session.getAttribute(SESSION_EXPIRE);
        // 无论对错都先清掉：一次一码，输错也要重新刷图
        clear(session);

        if (expected == null || expireAt == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先获取验证码");
        }
        if (Instant.now().getEpochSecond() > expireAt) {
            throw new BizException(ErrorCode.BAD_REQUEST, "验证码已过期，请点击图片刷新");
        }
        if (!expected.equalsIgnoreCase(input.trim())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "验证码错误");
        }
    }

    public void clear(HttpSession session) {
        session.removeAttribute(SESSION_CODE);
        session.removeAttribute(SESSION_EXPIRE);
    }

    private static String randomCode(int len) {
        char[] buf = new char[len];
        for (int i = 0; i < len; i++) {
            buf[i] = ALPHABET[RANDOM.nextInt(ALPHABET.length)];
        }
        return new String(buf);
    }

    private String toPngBase64(String code) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(28, 30, 36));
            g.fillRect(0, 0, width, height);

            // 干扰线
            for (int i = 0; i < 5; i++) {
                g.setColor(randomNoiseColor());
                g.drawLine(RANDOM.nextInt(width), RANDOM.nextInt(height),
                        RANDOM.nextInt(width), RANDOM.nextInt(height));
            }
            // 噪点
            for (int i = 0; i < width * height / 18; i++) {
                g.setColor(randomNoiseColor());
                g.fillRect(RANDOM.nextInt(width), RANDOM.nextInt(height), 1, 1);
            }

            int step = width / (code.length() + 1);
            for (int i = 0; i < code.length(); i++) {
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22 + RANDOM.nextInt(4)));
                g.setColor(new Color(220 + RANDOM.nextInt(30), 170 + RANDOM.nextInt(40), 70 + RANDOM.nextInt(40)));
                int x = step * (i + 1) - 8;
                int y = height / 2 + 8 + RANDOM.nextInt(5) - 2;
                double angle = (RANDOM.nextDouble() - 0.5) * 0.45;
                g.rotate(angle, x, y);
                g.drawString(String.valueOf(code.charAt(i)), x, y);
                g.rotate(-angle, x, y);
            }
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "验证码生成失败", e);
        }
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private static Color randomNoiseColor() {
        return new Color(60 + RANDOM.nextInt(80), 60 + RANDOM.nextInt(80), 60 + RANDOM.nextInt(80));
    }
}
