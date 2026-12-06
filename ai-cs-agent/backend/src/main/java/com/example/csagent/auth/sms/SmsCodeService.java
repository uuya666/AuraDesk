package com.example.csagent.auth.sms;

import com.example.csagent.auth.vo.SmsSendVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.mapper.CustomerMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 手机短信验证码：发送、限流、校验。
 *
 * <p>码存在进程内存，重启即失效；多实例请换 Redis。
 * 注册 / 登录场景互不串码，且发送前会按场景校验手机号是否已注册。
 */
@Service
public class SmsCodeService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CustomerMapper customerMapper;
    private final SmsSender smsSender;

    private final int codeLength;
    private final int ttlSeconds;
    private final int resendSeconds;
    private final int maxPerHour;
    private final boolean exposeCode;

    /** key = scene:phone → 当前有效验证码 */
    private final ConcurrentHashMap<String, CodeEntry> codes = new ConcurrentHashMap<>();
    /** key = scene:phone → 一小时内发送时间戳队列 */
    private final ConcurrentHashMap<String, Deque<Long>> sendHistory = new ConcurrentHashMap<>();

    public SmsCodeService(
            CustomerMapper customerMapper,
            SmsSender smsSender,
            @Value("${app.auth.sms.code-length:6}") int codeLength,
            @Value("${app.auth.sms.ttl-seconds:300}") int ttlSeconds,
            @Value("${app.auth.sms.resend-seconds:60}") int resendSeconds,
            @Value("${app.auth.sms.max-per-hour:5}") int maxPerHour,
            @Value("${app.auth.sms.expose-code:true}") boolean exposeCode) {
        if (codeLength < 4 || codeLength > 8) {
            throw new IllegalArgumentException("sms.code-length 需在 4~8");
        }
        this.customerMapper = customerMapper;
        this.smsSender = smsSender;
        this.codeLength = codeLength;
        this.ttlSeconds = ttlSeconds;
        this.resendSeconds = resendSeconds;
        this.maxPerHour = maxPerHour;
        this.exposeCode = exposeCode;
    }

    /**
     * 发送验证码。
     *
     * <ul>
     *   <li>REGISTER：手机号尚未注册才能发</li>
     *   <li>LOGIN：手机号必须已注册</li>
     *   <li>同一手机号同一场景：resend-seconds 内不能重发；每小时最多 max-per-hour 次</li>
     * </ul>
     */
    public SmsSendVO send(String phone, SmsScene scene) {
        String normalized = phone.trim();
        assertPhoneForScene(normalized, scene);

        String key = key(scene, normalized);
        long now = Instant.now().getEpochSecond();

        CodeEntry existing = codes.get(key);
        if (existing != null && now - existing.sentAt() < resendSeconds) {
            long wait = resendSeconds - (now - existing.sentAt());
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS,
                    "发送过于频繁，请 " + wait + " 秒后再试");
        }

        Deque<Long> history = sendHistory.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (history) {
            while (!history.isEmpty() && now - history.peekFirst() >= 3600) {
                history.pollFirst();
            }
            if (history.size() >= maxPerHour) {
                throw new BizException(ErrorCode.TOO_MANY_REQUESTS,
                        "该手机号一小时内发送次数已达上限（" + maxPerHour + " 次），请稍后再试");
            }
        }

        String code = randomDigits(codeLength);
        smsSender.send(normalized, code, scene);

        codes.put(key, new CodeEntry(code, now, now + ttlSeconds));
        synchronized (history) {
            history.addLast(now);
        }

        return new SmsSendVO(ttlSeconds, resendSeconds, exposeCode ? code : null);
    }

    /**
     * 校验并消费验证码（一次性）。
     *
     * @throws BizException 400 未发送 / 过期 / 不匹配
     */
    public void verifyAndConsume(String phone, SmsScene scene, String input) {
        if (!StringUtils.hasText(input)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请输入短信验证码");
        }
        String key = key(scene, phone.trim());
        CodeEntry entry = codes.get(key);
        // 无论对错都清掉，防止暴力撞码；输错需重新获取
        codes.remove(key);

        if (entry == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先获取短信验证码");
        }
        long now = Instant.now().getEpochSecond();
        if (now > entry.expireAt()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "短信验证码已过期，请重新获取");
        }
        if (!entry.code().equals(input.trim())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "短信验证码错误");
        }
    }

    private void assertPhoneForScene(String phone, SmsScene scene) {
        Customer exists = customerMapper.selectOne(Wrappers.lambdaQuery(Customer.class)
                .eq(Customer::getPhone, phone)
                .last("limit 1"));
        if (scene == SmsScene.REGISTER && exists != null) {
            throw new BizException(ErrorCode.CONFLICT, "手机号 " + phone + " 已注册，请直接登录");
        }
        if (scene == SmsScene.LOGIN && exists == null) {
            // 不暴露「未注册」细节也可以，这里与注册对称给出明确指引，便于演示
            throw new BizException(ErrorCode.NOT_FOUND, "该手机号尚未注册，请先注册");
        }
    }

    private static String key(SmsScene scene, String phone) {
        return scene.name() + ":" + phone;
    }

    private static String randomDigits(int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    private record CodeEntry(String code, long sentAt, long expireAt) {
    }
}
