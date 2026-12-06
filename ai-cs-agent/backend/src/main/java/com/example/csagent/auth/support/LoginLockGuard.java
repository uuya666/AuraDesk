package com.example.csagent.auth.support;

import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录口令错误次数管控：同一账号连续失败达到上限后进入冷静期，期间拒绝再试。
 *
 * <p>当前用进程内 Map 记录，重启即清空；多实例部署时请换成 Redis，
 * key 仍建议用 {@code id:{customerId}} / {@code acct:...} 这套约定。
 */
@Component
public class LoginLockGuard {

    private final int maxFailures;
    private final Duration cooldown;

    private final ConcurrentHashMap<String, Attempt> store = new ConcurrentHashMap<>();

    public LoginLockGuard(
            @Value("${app.auth.login-lock.max-failures:5}") int maxFailures,
            @Value("${app.auth.login-lock.cooldown-minutes:15}") int cooldownMinutes) {
        if (maxFailures < 1) {
            throw new IllegalArgumentException("max-failures 至少为 1");
        }
        if (cooldownMinutes < 1) {
            throw new IllegalArgumentException("cooldown-minutes 至少为 1");
        }
        this.maxFailures = maxFailures;
        this.cooldown = Duration.ofMinutes(cooldownMinutes);
    }

    /** 冷静期内直接拒绝，避免无谓的口令比对 */
    public void assertNotLocked(String key) {
        Attempt attempt = store.get(key);
        if (attempt == null) {
            return;
        }
        Instant until = attempt.lockedUntil();
        if (until == null) {
            return;
        }
        Instant now = Instant.now();
        if (now.isBefore(until)) {
            throw locked(until);
        }
        // 冷静期已过：清掉旧记录，重新计次
        store.remove(key, attempt);
    }

    /** 登录成功：清掉失败计数与冷静期 */
    public void clear(String key) {
        store.remove(key);
    }

    /**
     * 记一次失败并抛出业务异常。
     *
     * <ul>
     *   <li>未达上限：401，提示还可尝试几次</li>
     *   <li>达到上限：429，进入冷静期</li>
     * </ul>
     */
    public void recordFailure(String key) {
        Instant now = Instant.now();
        Attempt next = store.compute(key, (k, old) -> {
            if (old != null && old.lockedUntil() != null && now.isBefore(old.lockedUntil())) {
                // 已在冷静期（一般会被 assertNotLocked 拦住，这里兜底）
                return old;
            }
            int failures = (old == null || old.lockedUntil() != null) ? 1 : old.failures() + 1;
            if (failures >= maxFailures) {
                return new Attempt(failures, now.plus(cooldown));
            }
            return new Attempt(failures, null);
        });

        Instant until = next.lockedUntil();
        if (until != null && Instant.now().isBefore(until)) {
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS,
                    "密码错误次数过多，账号已进入冷静期，请 " + remainText(until) + " 后再试");
        }
        int remain = Math.max(0, maxFailures - next.failures());
        throw new BizException(ErrorCode.UNAUTHORIZED,
                "账号或密码错误，还可尝试 " + remain + " 次");
    }

    private BizException locked(Instant until) {
        return new BizException(ErrorCode.TOO_MANY_REQUESTS,
                "账号处于冷静期，请 " + remainText(until) + " 后再试");
    }

    private static String remainText(Instant until) {
        long seconds = Math.max(0, Duration.between(Instant.now(), until).getSeconds());
        long minutes = seconds / 60;
        long rest = seconds % 60;
        if (minutes > 0) {
            return minutes + " 分 " + rest + " 秒";
        }
        return rest + " 秒";
    }

    /** 测试 / 运维查看：当前配置的失败上限 */
    public int maxFailures() {
        return maxFailures;
    }

    Duration cooldown() {
        return cooldown;
    }

    private record Attempt(int failures, Instant lockedUntil) {
    }
}
