package com.example.csagent.auth.support;

import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 口令失败计数与冷静期：达到上限后拒绝登录，成功登录应清零。
 */
class LoginLockGuardTest {

    @Test
    @DisplayName("连续失败未达上限：401 并提示剩余次数")
    void failureBelowLimitKeepsUnauthorized() {
        LoginLockGuard guard = new LoginLockGuard(5, 15);
        String key = "id:1";

        assertThatThrownBy(() -> guard.recordFailure(key))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    BizException ex = (BizException) e;
                    assertThat(ex.getCode()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
                    assertThat(ex.getMessage()).contains("还可尝试 4 次");
                });
    }

    @Test
    @DisplayName("第 5 次失败进入冷静期：429")
    void fifthFailureEntersCooldown() {
        LoginLockGuard guard = new LoginLockGuard(5, 15);
        String key = "id:2";

        for (int i = 0; i < 4; i++) {
            try {
                guard.recordFailure(key);
            } catch (BizException ignored) {
                // 前四次预期抛 401
            }
        }

        assertThatThrownBy(() -> guard.recordFailure(key))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    BizException ex = (BizException) e;
                    assertThat(ex.getCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS.getCode());
                    assertThat(ex.getMessage()).contains("冷静期");
                });

        assertThatThrownBy(() -> guard.assertNotLocked(key))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(ErrorCode.TOO_MANY_REQUESTS.getCode()));
    }

    @Test
    @DisplayName("登录成功 clear 后可重新计次")
    void clearResetsCounter() {
        LoginLockGuard guard = new LoginLockGuard(3, 15);
        String key = "id:3";

        try {
            guard.recordFailure(key);
        } catch (BizException ignored) {
        }
        guard.clear(key);

        assertThatThrownBy(() -> guard.recordFailure(key))
                .satisfies(e -> assertThat(((BizException) e).getMessage()).contains("还可尝试 2 次"));
    }
}
